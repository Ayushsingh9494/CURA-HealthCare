# CURA — Progress Log

## Current Phase: Milestone 7 (AI triage) Complete ✅

---

## Milestone Status

| Milestone | Status | Started | Completed |
|-----------|--------|---------|-----------|
| M0 — Documentation & Architecture | ✅ Complete | 2026-10-26 | 2026-10-26 |
| M1 — Foundation | ✅ Implemented and tested | 2026-10-26 | 2026-10-26 |
| M2 — Authentication | ✅ Implemented and tested | 2026-10-26 | 2026-10-26 |
| M3 — Doctor & Appointments | ✅ Implemented and tested | 2026-12-01 | 2026-12-01 |
| M4 — Medical Records | ✅ Implemented and tested | 2026-12-01 | 2026-12-01 |
| M5 — Prescriptions & OCR | ✅ Implemented and tested | 2026-12-01 | 2026-12-01 |
| M6 — Medication Reminders | ✅ Implemented and tested | 2026-12-01 | 2026-12-01 |
| M7 — Triage | ✅ Implemented and tested | 2026-12-01 | 2026-12-01 |
| M8 — Emergency SOS | ⏳ Planned | — | — |
| M9 — Video Consultations | ⏳ Planned | — | — |
| M10 — Integration & Demo | ⏳ Planned | — | — |

---

## M7 — AI Triage with the team-trained model (2026-12-01)

Gemini replaced by a team-trained model (DL-16). See `ml/README.md` and `ml/reports/triage-evaluation.md`.

- Dataset: DDXPlus (synthetic, CC BY 4.0), 1.3 M patients, 49 conditions, severity 1-5.
- Model: logistic regression, 217 features (sex, age, 208 yes/no questions as +1 / -1 / 0 not asked), exported to
  ONNX (55 KB); ONNX output matches scikit-learn to 1.8e-6.
- Test results (134,529 unseen patients): with all follow-ups answered, 99.7% of emergencies caught, 0.5% under-triage.
- Seven deterministic red-flag rules (`red-flags.json`): 89% of emergencies alone, 7.1% false alarms.
- Short adaptive interview (~14 questions, rules + model): ~91% of emergencies caught, ~4% under-triage.
- **Connected to the app:**
  - Flyway `V9__create_triage_sessions.sql` (answers as JSON, urgency, specialty, red-flag rule, model version;
    the predicted condition is never stored).
  - `com.cura.triage`: `TriageModel` loads the ONNX model with ONNX Runtime 1.17.3; `TriageEngine` is a Java port of
    `ml/scripts/simulate_interview.py` (red-flag screening first, then adaptive questions, 12-25 questions, never
    "self-care"); `TriageService` + `TriageController` (`/api/v1/triage`, PATIENT only, audited).
  - Frontend: patient "Symptom check" page (age, sex, main complaint, yes/no questions, result with the disclaimer,
    red-flag reason, and a link to doctors of the suggested specialty; emergencies show the 112 instruction instead).
- Tests: 299 backend tests pass, 23 new (`TriageEngineTest` 7, including a **Java vs Python parity test** of the
  model's probabilities; `TriageServiceTest` 8; `TriageControllerTest` 8). Browser review: 10/10 checks.
- Fix during integration: ONNX Runtime 1.32 crashed the JVM on Windows (needs msvcp140 >= 14.40; the JDK ships and
  loads 14.36). Pinned to 1.17.3, which supports this model (IR 8, opset 17).
- Known limitations: in a short interview ~91% of emergencies are caught and ~4% of patients are under-triaged
  (simulation on synthetic data); improving this is the AI/ML members' next task. Sex options are F/M only because
  the training data has only those values.

---

## M6 — Medication Reminders (2026-12-01)

Owner approved M6 with mock-first notifications (DL-08).

### What changed
- Flyway `V8__create_medication_reminders.sql`: `notifications` (in-app inbox), `medication_reminders`,
  `reminder_deliveries` with UNIQUE `(reminder_id, scheduled_for)` so an occurrence can fire only once.
- `com.cura.notification`: `NotificationProvider` interface, `MockNotificationProvider` (stores an in-app notification,
  logs ids only), `NotificationService`, `NotificationController` (`/api/v1/notifications`, unread count, mark read).
- `com.cura.medication`: `MedicationReminder` (time of day, weekdays, IANA time zone, start/end date, active),
  `ReminderService` (CRUD; a linked reminder needs a line on the patient's own VERIFIED prescription and copies its
  name and dosage), `ReminderDispatchService` + `ReminderScheduler` (`@Scheduled`, every minute, injectable clock).
- Scheduler rules: an occurrence is due in `(now - 5 min, now]` in the reminder's own zone; older ones are skipped,
  not sent late; inactive, ended, not-yet-started and wrong-weekday reminders never fire; one failure never blocks
  the others (separate short transactions per occurrence).
- Frontend: `/reminders` (patient: create, edit, turn off/on, next due, last sent), "Remind me" on verified
  prescription lines, notification bell with unread badge (refreshed every 30 s) in the navbar for every role.

### Tests
- 276 backend tests pass, 46 new: `ReminderDispatchServiceTest` (11), `ReminderServiceTest` (13),
  `ReminderControllerTest` (14, reminders + notifications), `NotificationServiceTest` (7), plus 1 Gemini bean test.
- Browser review against the real backend, PostgreSQL and the real per-minute scheduler: 16/16 checks; the reminder
  set two minutes ahead was delivered exactly once at its minute and appeared in the bell. Review data deleted.

### Bugs found and fixed during the review
- **Reminder time shifted by the server time zone.** `hibernate.jdbc.time_zone=UTC` (right for timestamps) also
  converts SQL `TIME` values: 21:49 IST was stored as 16:19 and would fire 5.5 h early on a UTC server.
  The time is now stored as `reminder_minute` (minutes after midnight, INTEGER), which is never converted.
  V8 had not been committed, so it was corrected in place and re-applied on the local database (it held only test data).
- **`GeminiOcrProvider` could not be created by Spring** (two constructors, none marked `@Autowired`); only visible with
  `AI_PROVIDER=gemini`. Fixed, with a test that builds the bean as Spring does.

### Known limitations
- Notifications are in-app only (no SMS, email or push).
- A reminder missed by more than 5 minutes (server down) is skipped rather than sent late.

### Next milestone (approved 2026-12-01)
Replace Gemini with models the team trains: a triage model (symptoms -> urgency, specialty) and Tesseract OCR plus a
trained prescription-line parser, trained in Python, exported to ONNX and run inside the Java backend. See DL-16.

---

## M5 — Prescriptions & OCR (2026-12-01)

Owner approved M5 with the mock OCR provider as default and Gemini as an opt-in option (DL-03).

### What changed
- Flyway `V7__create_prescriptions.sql`: `prescriptions`, `prescription_items`; trigger
  `trg_prescription_image_immutable` rejects any change to `original_image_path` once set (verified with direct SQL).
- `com.cura.prescription.ocr`: `OcrProvider` interface; `MockOcrProvider` (default, deterministic, one low-confidence
  line); `GeminiOcrProvider` (`AI_PROVIDER=gemini` + `GEMINI_API_KEY`; REST `generateContent` with a JSON response
  schema, timeouts, no logging of image/text/key). Default model changed to `gemini-2.5-flash` (1.5 is retired).
- `PrescriptionService`: create (optional image, stored once), read/list, manual lines, corrections, verification.
  `PrescriptionOcrService`: claim -> provider call outside any transaction -> store result (COMPLETED / FAILED).
- `GenericNameLookup`: small synthetic brand -> generic dictionary (handles strengths and OCR "5OO").
- `UploadValidator` (common): signature-based PDF/PNG/JPEG checks shared by attachments and prescription images.
- Frontend: "Prescriptions" section on the record page (create with optional image), `/prescriptions/:id`
  (image preview, Read with OCR, flagged lines highlighted, Looks correct / Correct / Exclude, add line,
  Verify / Flag). Patients see "being reviewed" until VERIFIED, then only included lines.

### Safety rules (AGENTS.md "never silently modify a prescription", "preserve original images")
| Rule | Enforcement |
|------|-------------|
| Original image never replaced | entity columns `updatable = false` + DB trigger |
| OCR is only a proposal | items start unreviewed; status stays UNVERIFIED until the doctor's explicit `PUT /verify` |
| Low-confidence lines checked | `VERIFIED` refused (422) while any flagged line is unreviewed; Verify button disabled in UI |
| Corrections are traceable | `extracted_text` snapshot is immutable; `reviewed_by`/`reviewed_at`; every change audited |
| Verified = locked | further OCR / item / verify calls return 422 |
| Patients never see unverified AI output | items and raw text withheld until VERIFIED; excluded lines never shown to patients |

### Tests
- 230 backend tests pass (`mvn test`), 60 new: `PrescriptionServiceTest` (24), `PrescriptionOcrServiceTest` (8),
  `GeminiOcrProviderTest` (6, mocked HTTP — no network/key), `GenericNameLookupTest` (5),
  `PrescriptionControllerTest` (17).
- Browser end-to-end review in headless Edge against the real backend + PostgreSQL: 22/22 checks (create with image,
  OCR, flagged review, correction keeps original reading, manual + excluded lines, verify locks, patient visibility,
  other patient denied, admin read). Review data was deleted afterwards; the owner's own data was left untouched.

### Fixes found during the review
- Excluded lines were visible to patients after verification -> now hidden from patients only.
- The image preview fetched twice under React StrictMode (two audited downloads per view) -> fetched via React Query.

### Known limitations
- Gemini has not been exercised against the live API (no key configured); only mocked HTTP tests.
- OCR runs synchronously in the request; a crash mid-OCR would leave the status PROCESSING (no recovery job yet).
- Generic-name data is a 20-brand synthetic sample, not a drug database.

---

## M4 — Electronic Medical Records (2026-12-01)

Owner approved M4 with local-disk file storage (DL-02).

### What changed
- Flyway `V5__create_emr.sql`: `medical_records` (adds `title`), `record_attachments` (unique storage key, size > 0).
- Flyway `V6__create_audit_logs.sql`: `audit_logs` with an `outcome` column (SUCCESS / DENIED); see DL-13 for how this
  differs from the planned V9 schema.
- `com.cura.common.storage`: `FileStorageService` interface + `LocalFileStorageService` (UUID file names, path-traversal
  guard, root at `cura.file-storage.upload-dir`, default `backend/uploads/`, gitignored).
- `com.cura.audit`: `@Audited` annotation, `AuditAspect` (Spring AOP), `AuditService` (`REQUIRES_NEW`, never breaks the
  request), `AuditLog`. Logs identifiers and request metadata only — never record contents.
- `com.cura.emr`: `MedicalRecord`, `RecordAttachment`, `RecordAccessPolicy` (all access rules in one class),
  `MedicalRecordService`, `AttachmentService` (PDF/PNG/JPEG only, verified by file signature, 10 MB),
  `MedicalRecordController`.
- `GlobalExceptionHandler`: 400 for missing multipart parts / parameters, 415 for unsupported Content-Type,
  405 for unsupported HTTP methods (previously all 500).
- Frontend: `/records` (patient: own records; doctor: records written, or `?patientId=` history), `/records/:id`
  (details, edit for the author, attachment upload/download), `/records/new` from a confirmed/completed appointment
  ("Write record" on the doctor's schedule); Navbar "Records".

### Access rules (enforced in `RecordAccessPolicy`, details in DL-13)
| Who | Read | Write / edit | Upload |
|-----|------|--------------|--------|
| Patient | Own records, incl. confidential | — | To own records |
| Authoring doctor | Own records, incl. confidential | Create (CONFIRMED/COMPLETED appointment), edit | Yes |
| Other doctor | Non-confidential, only with a CONFIRMED/COMPLETED appointment with the patient | — | — |
| Admin | Non-confidential, by id (audited) | — | — |

### Tests
- 170 backend tests pass (`mvn test`), 70 new: `RecordAccessPolicyTest` (10), `MedicalRecordServiceTest` (16),
  `AttachmentServiceTest` (11), `LocalFileStorageServiceTest` (6), `AuditAspectTest` (6),
  `MedicalRecordControllerTest` (21).
- Manual end-to-end check on PostgreSQL 18: 24 checks (create/read/list/edit permissions, patient A vs B, confidential
  vs admin, disguised-executable upload rejected, download bytes identical, audit rows for SUCCESS and DENIED).
  Smoke data, files and audit rows were deleted afterwards.
- Frontend `npm run build` passes.

### Roadmap acceptance criteria
All M4 criteria in `IMPLEMENTATION_ROADMAP.md` are met.

### Known limitations
- Attachments cannot be deleted (clinical records are append-only in this prototype).
- No admin UI for browsing the audit log yet (entries are in `audit_logs`).
- Files are not encrypted at rest and not virus-scanned; acceptable only for synthetic data.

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
| Medical record creation | emr | Implemented and tested |
| File upload (lab reports, imaging) | emr | Implemented and tested |
| Record access controls | emr | Implemented and tested |
| Audit logging | audit | Implemented and tested (EMR operations) |
| Prescription image upload | prescription | Implemented and tested |
| OCR extraction (Gemini) | prescription | Mocked or simulated (mock default; Gemini implemented, tested with mocked HTTP only) |
| Doctor verification workflow | prescription | Implemented and tested |
| Generic medicine comparison | prescription | Partially implemented (generic name lookup from a small synthetic list) |
| Medication reminders | medication | Implemented and tested |
| Mock notification delivery | notification | Mocked or simulated (in-app inbox) |
| Deterministic red-flag rules | triage | Implemented and tested |
| AI-assisted triage guidance | triage | Implemented and tested (team-trained model, synthetic data) |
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
