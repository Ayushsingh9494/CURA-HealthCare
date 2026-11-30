# CURA — Progress Log

## Current Phase: Milestone 3 Complete ✅

---

## Milestone Status

| Milestone | Status | Started | Completed |
|-----------|--------|---------|-----------|
| M0 — Documentation & Architecture | ✅ Complete | 2026-10-26 | 2026-10-26 |
| M1 — Foundation | ✅ Implemented and tested | 2026-10-26 | 2026-10-26 |
| M2 — Authentication | ✅ Implemented and tested | 2026-10-26 | 2026-10-26 |
| M3 — Doctor & Appointments | ✅ Implemented and tested | 2026-12-01 | 2026-12-01 |
| M4 — Medical Records | ⏳ Planned | — | — |
| M5 — Prescriptions & OCR | ⏳ Planned | — | — |
| M6 — Medication Reminders | ⏳ Planned | — | — |
| M7 — Triage | ⏳ Planned | — | — |
| M8 — Emergency SOS | ⏳ Planned | — | — |
| M9 — Video Consultations | ⏳ Planned | — | — |
| M10 — Integration & Demo | ⏳ Planned | — | — |

---

## M3 — Doctor Directory & Appointments (2026-12-01)

### What changed
- Flyway `V2__create_hospitals_and_doctors.sql`: `hospitals` (lat/long columns), `doctors`; seeds 4 synthetic hospitals and
  5 synthetic doctor accounts (password `Doctor@1234`) across Cardiology, Dermatology, Neurology, General Medicine.
- Flyway `V3__create_appointments.sql`: `availability_slots`, `appointments`; partial unique index
  `uq_appointments_active_slot`; seeds 6 slots/day x 7 days per doctor (10:00-13:00 IST, relative to migration date).
- Backend `com.cura.doctor`: `Hospital`, `Doctor`, Specification-based directory search, `DoctorController`.
- Backend `com.cura.appointment`: `AvailabilitySlot`, `Appointment`, `SlotType`, `AppointmentStatus`,
  `findByIdWithLock` (`PESSIMISTIC_WRITE`), `AppointmentService` (book / cancel / list / get / open slots),
  `AppointmentController`, `SlotController`.
- `GlobalExceptionHandler`: 400 for `ConstraintViolationException`, type mismatches and malformed JSON; 403 (not 500)
  for Spring Security `@PreAuthorize` denials.
- `ClockConfig`: injectable UTC `Clock` for time-dependent logic.
- Frontend: `/doctors` directory (name search, specialization + video filters), `/doctors/:id` profile + slot picker +
  booking modal (handles 409), `/appointments` list with status badges and cancel; Navbar links.

### Tests
- 65 backend tests pass (`mvn test`): `AppointmentServiceTest` (21), `DoctorServiceTest` (6),
  `AppointmentControllerTest` (13), `DoctorControllerTest` (7) + existing M1/M2 suites.
- Manual end-to-end smoke test on PostgreSQL 18: two patients booking the same slot concurrently -> one 201, one 409;
  cancel -> slot freed -> rebooked by the other patient (201). Smoke data was deleted afterwards.
- Frontend `npm run build` passes. No Selenium/E2E tests yet.

### Test-infrastructure fixes (affect M2 tests too)
- `pom.xml`: `byte-buddy.version` overridden to 1.17.7 — Boot 3.3.5's Byte Buddy cannot mock concrete classes on JDK 24,
  so `AuthServiceTest` and every `@WebMvcTest` failed on this machine.
- Controller tests now `@MockBean JwtTokenProvider` instead of `@MockBean JwtAuthenticationFilter`: a mocked filter
  silently swallowed every request (200 + empty body), so the M2 controller tests could not pass as written.

### Follow-up (2026-12-01): doctor schedule management
- `DoctorScheduleService` + `DoctorScheduleController`:
  - `PUT /api/v1/appointments/{id}/status`: doctor confirms, completes or marks no-show, with optional notes
    (transition rules in DL-12).
  - `GET/POST /api/v1/doctors/me/slots`, `DELETE /api/v1/doctors/me/slots/{slotId}`: doctors publish consecutive
    slots (overlap -> 409) and withdraw open ones.
- Flyway `V4__fix_admin_seed_password.sql`: the V1 admin hash did not match `Admin@1234`, so the seeded admin could
  never sign in.
- Frontend: Confirm / Mark completed / No-show buttons on the doctor's schedule; new doctor-only `/availability` page.
- Tests: 100 backend tests pass, including `DoctorScheduleServiceTest` (21) and `DoctorScheduleControllerTest` (14).
  Manual end-to-end check on PostgreSQL 18 (18 status-code checks, all as expected); smoke data deleted.

### Known limitations
- COMPLETED / NO_SHOW cannot be verified end-to-end without waiting for a real slot to start (covered by unit tests).
- A slot that once held a cancelled booking cannot be deleted (kept for history).
- No admin CRUD for hospitals or doctors yet.

---

## M0 — Documentation & Architecture (In Progress)

### Completed
- [x] Repository initialized (`c:\Users\Ayush\Desktop\CURA\`)
- [x] `AGENTS.md` — agent behavioral rules
- [x] `docs/PROJECT_OVERVIEW.md` — project context and goals
- [x] `docs/ARCHITECTURE.md` — modular monolith, package structure, security architecture
- [x] `docs/DATABASE_SCHEMA.md` — 9 Flyway migrations, all tables, indexes, constraints
- [x] `docs/API_CONTRACTS.md` — all endpoint groups, request/response shapes, HTTP status codes
- [x] `docs/IMPLEMENTATION_ROADMAP.md` — 10 milestones with acceptance criteria
- [x] `docs/DECISION_LOG.md` — 8 open decisions awaiting owner approval
- [x] `docs/TESTING_STRATEGY.md` — unit, integration, API security, E2E strategy
- [x] `docs/PROGRESS.md` — this file
- [x] `docs/LEARNING_LOG.md` — initialized

### Awaiting Owner Approval (from DECISION_LOG.md)
- [ ] DL-01: JWT vs. Session auth
- [ ] DL-02: File storage strategy
- [ ] DL-03: OCR provider choice
- [ ] DL-04: Frontend state management
- [ ] DL-05: WebRTC approach (or defer M9)
- [ ] DL-06: Java version (21 LTS vs. 24)
- [ ] DL-07: PostGIS from M1 vs. defer to M8
- [ ] DL-08: Notification strategy

### Not Started
- [ ] Backend Spring Boot project scaffold
- [ ] Frontend Vite project scaffold
- [ ] `docker-compose.yml`
- [ ] `.env.example`
- [ ] Root `README.md`

---

## Feature Inventory (All Planned)

| Feature | Module | Status |
|---------|--------|--------|
| User registration & login | auth | Implemented and tested |
| JWT access + refresh tokens | auth | Implemented and tested |
| Role-based authorization | auth | Implemented and tested |
| User profile management | user | Implemented and tested |
| Doctor directory with search | doctor | Implemented and tested |
| Hospital management | doctor | Partially implemented (read-only listing; no admin CRUD) |
| Availability slot management | appointment | Implemented and tested |
| Appointment booking (conflict-safe) | appointment | Implemented and tested |
| Appointment cancellation | appointment | Implemented and tested |
| Doctor confirm / complete / no-show | appointment | Implemented and tested |
| Medical record creation | emr | Planned |
| File upload (lab reports, imaging) | emr | Planned |
| Record access controls | emr | Planned |
| Audit logging | audit | Planned |
| Prescription image upload | prescription | Planned |
| OCR extraction (Gemini) | prescription | Planned |
| Doctor verification workflow | prescription | Planned |
| Generic medicine comparison | prescription | Planned |
| Medication reminders | medication | Planned |
| Mock notification delivery | notification | Planned |
| Deterministic red-flag rules | triage | Planned |
| AI-assisted triage guidance | triage | Planned |
| Emergency SOS | emergency | Planned |
| PostGIS responder proximity search | emergency | Planned |
| Simulated responder assignment | emergency | Planned |
| WebRTC video consultations | appointment | Planned |
| Swagger UI | common | Planned |

---

## Known Issues / Blockers

| ID | Description | Blocking | Raised |
|----|-------------|---------|--------|
| B-01 | 8 decisions in DECISION_LOG.md need owner approval before M1 begins | M1 | 2026-10-26 |

---

*This file is updated after every milestone and significant change.*
