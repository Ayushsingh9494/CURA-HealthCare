# CURA — Learning Log

This log tracks concepts introduced at each milestone, viva questions, exercises,
and data-flow walkthroughs. Use it to study before your capstone viva.

---

## M0 — Architecture & Design Thinking

### Five Key Concepts

1. **Modular Monolith vs. Microservices**
   A modular monolith is a single deployable application with strong internal domain boundaries.
   Unlike microservices, there is no network overhead between domains, no distributed transaction
   complexity, and no separate deployment pipelines. For a capstone project, it lets you demonstrate
   clean architecture without operational overhead. The domain boundaries you set now make it
   straightforward to extract a service later if needed.

2. **Domain-Driven Package Structure**
   Organizing by feature (`com.cura.appointment`) rather than layer (`com.cura.service`) keeps
   related code co-located. When you need to change the appointment booking logic, you touch files
   in one package — not scattered across four. This is a well-established Java convention often
   called "packaging by feature."

3. **Provider / Interface Pattern for External Services**
   External dependencies (AI, notifications, OCR) are always accessed through a Java interface.
   Your service code calls `OcrProvider.extract(imageBytes)`, not `GeminiOcrProvider.extract(...)`.
   This means:
   - Unit tests use a `MockOcrProvider` — no real API calls, no cost, deterministic results.
   - You can swap Gemini for Google Cloud Vision by adding a new implementation class.
   - Spring selects the right implementation via `@Profile`.

4. **Why DTOs Must Separate the API from the Database**
   JPA entities are tied to the database schema. If you return them directly from a controller,
   you expose internal structure, risk lazy-loading errors (Jackson serializes a Hibernate proxy),
   and make it hard to change the schema without breaking the API. DTOs are the API contract.
   Entities are the storage contract. They evolve independently.

5. **JWT: Stateless Authentication**
   A JSON Web Token contains a self-describing claim set (user ID, role, expiry) signed with
   a secret key. The server does not store session state — it just validates the signature.
   This works well for a React SPA (token stored in memory, sent as `Authorization: Bearer ...`).
   The short expiry (15 min) limits damage if a token is stolen. Refresh tokens allow silent
   renewal without re-login.

---

### Three Viva-Style Questions

1. *Why did you choose a modular monolith instead of microservices for CURA?*
2. *How does the `OcrProvider` interface make your prescription module more testable?*
3. *What is the difference between an entity and a DTO, and why does it matter for security?*

---

### Code-Reading Exercise

Open [`docs/ARCHITECTURE.md`](ARCHITECTURE.md) and locate the **Layer Responsibilities** section.

**Exercise**: For the `AppointmentService.bookAppointment()` method (which you will implement in M3):
- Which layer validates the incoming JSON request?
- Which layer checks if the slot is already booked?
- Which layer performs the database write?
- Which layer constructs the HTTP response?

Write your answers before asking for the solution.

---

### Data-Flow Walkthrough: Patient books an appointment

```
1. Patient clicks "Book" in React UI
   → appointmentApi.book(doctorId, slotId, reason) [src/api/appointments.ts]
   → Axios sends POST /api/v1/appointments with JWT in Authorization header

2. Request reaches Spring Boot
   → JwtAuthenticationFilter validates token, sets SecurityContext
   → Dispatcher maps to AppointmentController.bookAppointment()

3. Controller layer
   → @Valid on BookAppointmentRequest: checks @NotNull, @NotBlank
   → If validation fails: GlobalExceptionHandler returns 400 with field errors
   → Calls appointmentService.bookAppointment(request, currentUserId)

4. Service layer (AppointmentService)
   → @Transactional begins
   → slotRepository.findByIdWithLock(slotId)  ← SELECT ... FOR UPDATE prevents race condition
   → If slot.isBooked() → throw ConflictException → transaction rolls back → 409 response
   → slot.setIsBooked(true), slot saved
   → new Appointment(...) created and saved
   → AuditAspect fires (Spring AOP) → audit_logs row written
   → @Transactional commits
   → Returns AppointmentResponse DTO

5. Controller maps DTO to ApiResponse<AppointmentResponse> → 201 Created

6. React receives 201 → navigates to "My Appointments" page
   → useAppointments hook refetches the list (React Query cache invalidation)
```

---

## M1 — Foundation

### Key Concepts
1. **Flyway Migrations**: Flyway enforces database schema versioning by tracking executed SQL scripts in `flyway_schema_history`. This eliminates drift across developer environments.
2. **Spring Boot Actuator**: Provides production-ready operational endpoints (`/actuator/health`, `/actuator/info`) without writing custom health check code.
3. **Stateless Security**: CSRF protection is disabled for REST APIs without browser session cookies, and session management is set to `STATELESS`.

---

## M2 — Authentication & JWT Security

### Key Concepts
1. **JWT Architecture & Claims**: Access tokens (15-min lifetime) carry user identity (`sub`), email, and role, cryptographically signed with HMAC-SHA256 (`Jwts.SIG.HS256`).
2. **Refresh Token Rotation**: Refresh tokens (7-day lifetime) are stored in the database. When exchanged, the old refresh token is revoked and a new pair is issued, preventing replay attacks.
3. **OncePerRequestFilter**: `JwtAuthenticationFilter` intercepts requests exactly once, extracts Bearer token, validates it, and injects `UserPrincipal` into Spring's `SecurityContextHolder`.
4. **Zustand Auth Store**: Lightweight state container persisting authentication tokens and user profile without Redux boilerplate.

### Viva-Style Questions
1. *Why do we use short-lived access tokens with database-backed refresh tokens instead of long-lived access tokens?*
2. *Where does `JwtAuthenticationFilter` sit in the Spring Security filter chain, and why before `UsernamePasswordAuthenticationFilter`?*
3. *How does refresh token rotation protect against stolen refresh tokens?*

---

## M3 — Doctor Directory & Appointments

### Key Concepts
1. **Pessimistic locking (`SELECT ... FOR UPDATE`)**: `@Lock(LockModeType.PESSIMISTIC_WRITE)` makes PostgreSQL lock the
   slot row until the transaction ends. A second booking transaction blocks on the lock, then reads `is_booked = true`
   and is rejected with 409 — no check-then-act race.
2. **Partial unique indexes**: `UNIQUE ... WHERE status <> 'CANCELLED'` enforces "one active appointment per slot"
   while keeping cancelled history rows.
3. **JPA Specifications**: optional filters composed with `Specification.and(...)` avoid untyped-NULL parameter problems
   in `(:p IS NULL OR ...)` JPQL on PostgreSQL.
4. **`@EntityGraph`**: fetches associations (doctor -> user -> profile -> hospital) in one query, avoiding N+1 queries
   and `LazyInitializationException` with `open-in-view: false`.
5. **Injectable `Clock`**: time-dependent rules ("cannot book a slot that already started") become deterministic in tests.
6. **React Query invalidation**: after booking/cancelling, `['appointments']` and `['slots', doctorId]` are invalidated
   so lists refresh; a 409 also refreshes the slot picker.

7. **State machines in services**: the allowed appointment transitions live in one `switch` in
   `DoctorScheduleService.updateStatus`; anything else returns 422 rather than silently changing data.
8. **Range overlap check**: two half-open windows `[a, b)` and `[c, d)` overlap iff `a < d AND b > c` — the single
   condition used by `existsOverlapping` before publishing slots.
9. **`/me` resources**: deriving the doctor from the authenticated principal removes a whole class of IDOR bugs.

### Viva-Style Questions
1. *Why is checking `is_booked` and then updating it unsafe without a lock? Describe the interleaving that double-books.*
2. *Why does the cancel path lock the appointment row as well as the slot row?*
3. *Optimistic (`@Version`) vs. pessimistic locking — which suits slot booking and why?*
4. *Why can't `appointments.slot_id` simply be `UNIQUE` if cancelled slots must be re-bookable?*
5. *Why must a doctor not be able to mark an appointment COMPLETED before it starts? Where is that enforced, and why
   not only in the UI?*
6. *Why does `/doctors/me/slots` exist instead of `/doctors/{id}/slots` for writes?*

---

## M4 — Electronic Medical Records

### Key Concepts
1. **Policy object**: `RecordAccessPolicy` keeps every "who may read/edit/upload" rule in one testable class instead of
   scattering `if` checks across services.
2. **Relationship-based access**: doctors gain read access through a care relationship (confirmed/completed
   appointment), not through their role alone.
3. **AOP for cross-cutting concerns**: `@Audited` + an `@Around` aspect audits every EMR call without audit code in the
   business logic. Aspect order matters: it runs outside `@Transactional`.
4. **`REQUIRES_NEW` propagation**: the audit row commits independently, so a DENIED attempt is kept even though the
   business transaction rolls back.
5. **Never trust the client's file metadata**: content type is verified from magic bytes; stored names are UUIDs;
   storage keys are normalised and checked against the root to stop path traversal.
6. **Multipart uploads & streaming downloads**: `MultipartFile`, `ResponseEntity<Resource>`, `Content-Disposition`
   with RFC 5987 `filename*`; the browser downloads via an authenticated request -> `Blob` -> object URL.

### Viva-Style Questions
1. *Why is a renamed `.exe` with `Content-Type: application/pdf` rejected? What would happen if only the extension were checked?*
2. *Why must the audit entry for a denied read be written in a separate transaction?*
3. *What does `Path.normalize()` + `startsWith(root)` protect against? Give an attack string.*
4. *Why can't a doctor read a patient's history just because the patient booked (PENDING) an appointment?*
5. *Why does the download use a Blob instead of a plain `<a href>` link?*

---

## M5 — Prescriptions & OCR

### Key Concepts
1. **Human-in-the-loop AI**: OCR output is stored as unverified proposals; only an explicit doctor action makes it final.
2. **Strategy pattern + conditional beans**: `OcrProvider` with `@ConditionalOnProperty` swaps mock/Gemini by config.
3. **Short transactions around slow I/O**: `TransactionTemplate` claims (PROCESSING), calls the AI outside any
   transaction, then stores the result — no DB lock is held during a network call.
4. **Defence in depth for immutability**: JPA `updatable = false` plus a PostgreSQL trigger.
5. **Structured LLM output**: Gemini `responseSchema` + `responseMimeType: application/json`, then defensive parsing
   (clamp confidence, drop blank names, map failures to a safe message).
6. **Testing HTTP clients without the network**: `MockRestServiceServer` bound to a `RestClient.Builder`.

### Viva-Style Questions
1. *Why is a COMPLETED OCR result never re-run, and how does the doctor fix a wrong line instead?*
2. *Why is the AI call made outside the database transaction? What could go wrong if it were inside?*
3. *Why keep `extracted_text` after a correction? Who benefits from it?*
4. *Why are patients shown nothing until verification, rather than the AI proposals with a warning?*
5. *Is a model's self-reported confidence a probability? How would you calibrate the threshold?*

---

## M6 — Medication Reminders

### Key Concepts
1. **`@Scheduled` with an injectable `Clock`**: the job is a thin trigger; the logic takes "now" from a clock, so tests
   cover midnight, weekdays and time zones deterministically.
2. **Idempotency through the database**: claim-then-send with a unique constraint is safe across restarts and
   multiple servers; an in-memory "already sent" set is not.
3. **Wall-clock time vs instants**: a reminder is "21:30 in Asia/Kolkata", not a UTC instant; converting at the
   wrong layer (here, the JDBC driver) silently moves it. Store what the user meant, convert when computing occurrences.
4. **Failure isolation**: one short transaction per occurrence, so one failing notification does not roll back others.
5. **Polling UI**: the bell refreshes the unread count every 30 s with TanStack Query `refetchInterval`.

### Viva-Style Questions
1. *Why can't an in-memory flag guarantee a reminder is sent once? What does the unique constraint add?*
2. *A reminder is set for 21:30 IST and the server runs in UTC. Walk through how CURA decides when to fire it.*
3. *Why skip a reminder missed by 2 hours instead of sending it late?*
4. *Why does a linked reminder copy the medicine name instead of reading it from the prescription every time?*

---

*This log is updated after each milestone. Answers to exercises are not written until you attempt them.*
