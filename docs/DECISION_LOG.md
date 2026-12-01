# CURA — Decision Log

Decisions that materially affect architecture, security, cost, or scope are recorded here.
Any decision marked **AWAITING APPROVAL** must be resolved by Ayush before implementation proceeds.

Format: `DL-{n} | Date | Status | Decision`

---

## DL-01 | 2026-10-26 | APPROVED
### Authentication Strategy: JWT vs. Session Cookies

**Options**:
| Option | Pros | Cons |
|--------|------|------|
| **JWT (access + refresh)** | Stateless backend, works naturally with React SPA, easy to add to mobile later | Access token cannot be invalidated before expiry (mitigated by short 15-min window + refresh rotation) |
| Session Cookies + CSRF | Server-managed sessions, instant revocation | Requires sticky sessions or shared session store (Redis) in multi-instance deployment; more complex CORS setup |

**Recommendation**: JWT with 15-minute access token + 7-day refresh token stored in the database (enabling revocation on logout).

**Decision**: APPROVED. Implemented in Milestone 2.
**Decided by**: Ayush Singh
**Rationale**: Enables clean decoupled REST API and stateless Spring Security filter chain with database-persisted refresh token rotation.

---

## DL-02 | 2026-10-26 | APPROVED 2026-12-01 (local filesystem)
### File Storage: Local Filesystem vs. S3-Compatible

**Options**:
| Option | Pros | Cons |
|--------|------|------|
| **Local filesystem (dev)** | No cost, no external dependency, simple setup | Not suitable for multi-instance deployment; data lost if container is replaced |
| AWS S3 / Cloudflare R2 | Scalable, durable, CDN-friendly | Requires API keys, cost, adds external dependency |
| MinIO (self-hosted S3) | S3-compatible, free, dockerisable | Extra container to manage |

**Recommendation**: Use local filesystem with an abstracted `FileStorageService` interface for Milestone 1–8. Document the MinIO/S3 migration path. Switch only if deployment requires it.

**Awaiting your decision**: Accept recommendation? If you have an AWS free-tier account, S3 is also viable.

---

## DL-03 | 2026-10-26 | APPROVED 2026-12-01 (mock default, Gemini opt-in)
### OCR Provider: Gemini Vision vs. Tesseract vs. Google Cloud Vision

**Options**:
| Option | Pros | Cons |
|--------|------|------|
| **Gemini Vision API** | Already in stack (from CapAssist experience), structured extraction with prompting, no extra dependency | API cost per call, requires internet, output non-deterministic |
| Tesseract4J | Free, offline, open-source | Poorer accuracy on handwritten prescriptions, needs post-processing |
| Google Cloud Vision | High accuracy, structured results | Separate billing account, additional SDK |

**Recommendation**: Gemini Vision behind the `OcrProvider` interface. Use `MockOcrProvider` in all tests. If OCR quality is insufficient during testing, swap to Cloud Vision without changing the service layer.

**Awaiting your decision**: Accept Gemini? Do you want to evaluate Tesseract first?

---

## DL-04 | 2026-10-26 | APPROVED
### Frontend State Management: Zustand vs. React Context vs. Redux Toolkit

**Options**:
| Option | Pros | Cons |
|--------|------|------|
| **Zustand** | Minimal boilerplate, simple API, adequate for this scale | Less familiar if you've only seen Redux |
| React Context + useReducer | No extra library, built-in | Verbose for complex state, re-render performance issues at scale |
| Redux Toolkit | Mature, excellent devtools | Heavy boilerplate for a project of this size |

**Recommendation**: Zustand for auth state (user, tokens, role). Use React Query (TanStack Query) for server state (API data fetching, caching, invalidation). This is the modern React pattern.

**Decision**: APPROVED. Implemented in Milestone 2.
**Decided by**: Ayush Singh
**Rationale**: Zustand provides zero-boilerplate state management for authentication and session persistence, pairing smoothly with TanStack Query.

---

## DL-05 | 2026-10-26 | AWAITING APPROVAL
### WebRTC Signalling (Milestone 9): Simple-Peer vs. MediaSoup vs. Jitsi

**Options**:
| Option | Pros | Cons |
|--------|------|------|
| **Simple-Peer + Spring WebSocket** | Lightweight, peer-to-peer, no media server | Fails behind strict NAT; needs TURN server for production |
| MediaSoup | Production-grade SFU, scales to many participants | Complex setup, Node.js SFU process required |
| Jitsi Meet (iframe embed) | Zero implementation effort, fully featured | External dependency, not our own code — weak for capstone demonstration |

**Recommendation**: Simple-Peer with a Spring WebSocket signalling channel for Milestone 9 (1:1 video). Document the limitation. Add a TURN server only if demo environment requires it.

**Awaiting your decision**: Accept Simple-Peer? Defer entire M9 until M1–M8 are solid?

---

## DL-06 | 2026-10-26 | AWAITING APPROVAL
### Java Version: Java 21 LTS vs. Java 24

**Context**: Your CapAssist project already uses Java 24 with `--enable-preview`.
Spring Boot 3.x supports Java 21 (LTS) officially; Java 24 works but is not yet LTS.

**Recommendation**: Use Java 21 LTS for CURA. Reasons:
- Safer for capstone (no preview feature gotchas).
- Better CI/CD compatibility.
- Spring Boot 3.x has official LTS support guarantee for Java 21.
- Virtual threads (Project Loom) are fully available in Java 21.

**Awaiting your decision**: Java 21 or stick with Java 24 (same as CapAssist)?

---

## DL-07 | 2026-10-26 | AWAITING APPROVAL
### PostGIS: Enable From Milestone 1 vs. Only in Milestone 8

**Options**:
| Option | Pros | Cons |
|--------|------|------|
| **Enable PostGIS from the start** | Hospitals table uses `GEOGRAPHY` from V2; no migration to add extension later | Requires PostGIS-enabled Docker image from day one |
| Enable only in M8 | Simpler initial setup | Requires a retroactive migration to alter hospitals and add extension — risky |

**Recommendation**: Enable PostGIS from the start by using `postgis/postgis:16-3.4` as the Docker image. The extension is activated in V2 migration (`CREATE EXTENSION IF NOT EXISTS postgis`). No performance cost if unused.

**Awaiting your decision**: Accept? (This is low-risk and strongly recommended.)

---

## DL-08 | 2026-10-26 | APPROVED 2026-12-01 (mock-first, in-app inbox)
### Notification Delivery: Mock Only vs. Real Email via JavaMail

**Options**:
| Option | Pros | Cons |
|--------|------|------|
| **Mock provider only** | Zero infrastructure, zero cost, fully testable | No real notifications in demo |
| JavaMail + Gmail SMTP | Real email delivery in demo | Gmail SMTP requires app password or OAuth; potential spam-filter issues |
| SendGrid API | Reliable, good free tier | Another API key and external dependency |

**Recommendation**: Implement `MockNotificationProvider` first (logs to console + stores in-memory). The interface allows swapping to JavaMail or SendGrid with zero service-layer changes. For the capstone demo, mock notifications are sufficient and clearly labelled.

**Awaiting your decision**: Accept mock-first? Or set up real email from M6?

---

## DL-09 | 2026-12-01 | IMPLEMENTED (M3) — review requested
### Appointment-slot uniqueness: partial unique index instead of `UNIQUE(slot_id)`

**Problem**: The M3 brief specified `appointments.slot_id UNIQUE`. With that constraint a cancelled appointment keeps
holding the slot id, so a slot freed by cancellation could never be booked again (the INSERT would violate the constraint).
**Decision**: `CREATE UNIQUE INDEX uq_appointments_active_slot ON appointments(slot_id) WHERE status <> 'CANCELLED'`.
Cancelled rows keep their history; at most one active appointment per slot is still enforced by the database.
JPA maps `Appointment.slot` as `@ManyToOne`.
**Rationale**: Defence in depth — the pessimistic lock serialises bookings, and the index guarantees correctness
even if a code path ever bypasses the lock. `DataIntegrityViolationException` is translated to 409.

---

## DL-10 | 2026-12-01 | IMPLEMENTED (M3) — review requested
### Hospital location: latitude/longitude columns (PostGIS deferred)

**Decision**: Per the M3 brief, `hospitals` uses `latitude`/`longitude DOUBLE PRECISION` with range CHECKs instead of the
`GEOGRAPHY(POINT)` column in DATABASE_SCHEMA.md. DL-07 (PostGIS timing) remains open; a later migration can add a
geography column for M8 proximity search.

---

## DL-11 | 2026-12-01 | IMPLEMENTED (M3) — review requested
### Byte Buddy override for JDK 24 test runs

**Decision**: `<byte-buddy.version>1.17.7</byte-buddy.version>` in `pom.xml`. The project targets Java 21 bytecode, but the
only installed JDK is 24; Boot 3.3.5's Byte Buddy 1.14.x cannot instrument classes on JDK 24, which broke Mockito.
Remove the override when upgrading to a Boot version that manages Byte Buddy >= 1.17 (or when building on JDK 21).

---

## DL-12 | 2026-12-01 | IMPLEMENTED (M3) — review requested
### Doctor-managed appointment lifecycle and slots

**Decision**:
- A single `PUT /appointments/{id}/status` endpoint (doctor only) replaces the planned separate `/complete` and
  `/doctor-notes` endpoints. Transitions are enforced server-side: PENDING -> CONFIRMED before the slot ends;
  PENDING/CONFIRMED -> COMPLETED/NO_SHOW only once the slot has started. Cancellation stays on `/cancel`.
- COMPLETED/NO_SHOW are allowed directly from PENDING so an unconfirmed visit can still be closed out.
- Doctors manage their own slots under `/doctors/me/slots` (identity from the JWT, not a path id), so a doctor can never
  address another doctor's schedule by changing a URL.
- A slot referenced by any appointment (even a cancelled one) cannot be deleted; appointment history is never deleted.

---

## DL-13 | 2026-12-01 | IMPLEMENTED (M4) — review requested
### EMR access rules, audit design and migration numbering

**Decisions**:
- **Care relationship** = the doctor has a CONFIRMED or COMPLETED appointment with the patient (PENDING does not count,
  so booking alone does not open a patient's history to a doctor).
- **Confidential records** are readable only by the patient and the authoring doctor; admins and other treating doctors
  are refused (and the refusal is audited). The API contract listed ADMIN as a reader; this narrows it to
  non-confidential records.
- Records are created only from an appointment (patient/doctor derived server-side); only the author may edit.
  Patients upload to their own records but cannot create records. Attachments are never deleted.
- **Uploads**: PDF/PNG/JPEG only, verified by magic bytes, 10 MB cap (servlet limit stays 20 MB).
- **Audit**: `@Audited` + Spring AOP aspect (as in ARCHITECTURE.md). Entries are written in `REQUIRES_NEW` so DENIED
  attempts survive rollback; audit failures are logged and never fail the request. Not-found/validation errors are not
  audited (nothing was disclosed). Patient-history lists record the patient id (`resource_type = PATIENT_RECORDS`).
- **Schema deviations from DATABASE_SCHEMA.md**: EMR is `V5` (V4 was used for the admin password fix) and audit is
  `V6` (planned as V9 with consent records; consent is deferred). `audit_logs.ip_address` is `VARCHAR(45)` not `INET`
  and `additional_data JSONB` is replaced by an `outcome` column — both keep Hibernate `validate` and the H2 test
  profile working. `medical_records.title` was added for list views.

---

## DL-14 | 2026-12-01 | IMPLEMENTED (M5) — review requested
### Prescription verification model

**Decisions**:
- Provider chosen by property (`cura.ai.provider`, `@ConditionalOnProperty`) rather than `@Profile("test")`, so the
  mock is also the default for local demos; Gemini needs `AI_PROVIDER=gemini` and `GEMINI_API_KEY`.
- Only the record's authoring doctor may create, OCR, correct and verify; readers of the record may read.
- Patients see no medicine lines until VERIFIED, and never see excluded lines.
- OCR runs only from NOT_REQUESTED or FAILED; a COMPLETED result is never overwritten (doctor corrects instead).
- A provider failure is returned as `200` with `ocrStatus=FAILED` (expected outcome), not a 5xx.
- Gemini confidence is the model's self-reported estimate (not calibrated); threshold configurable (default 0.75).
- Schema deviations from DATABASE_SCHEMA.md: shipped as `V7`; `ocr_status` uses NOT_REQUESTED instead of PENDING;
  added image metadata, `ocr_provider`, `ocr_error`, item `source`, `confidence`, `extracted_text`, `is_reviewed`,
  `is_excluded`, `reviewed_by/at`; immutability trigger.

---

## DL-15 | 2026-12-01 | IMPLEMENTED (M6) — review requested
### Reminder scheduling and storage

**Decisions**:
- Time of day is stored as `reminder_minute` (minutes after midnight) plus an IANA `timezone`, not as SQL `TIME`:
  `hibernate.jdbc.time_zone=UTC` shifts `TIME` values by the server's offset (found in the browser review).
- Exactly-once delivery is enforced by the database (UNIQUE `(reminder_id, scheduled_for)`), not by in-memory state,
  so overlapping runs, restarts or a second server cannot send twice.
- Occurrences missed by more than `cura.reminders.catch-up-minutes` (default 5) are skipped, not sent late.
- Linked reminders copy the medicine name and dosage from the verified prescription line; later prescription
  corrections cannot silently change an active reminder.
- Planned as `V6` in DATABASE_SCHEMA.md; shipped as `V8` with the notifications and deliveries tables added.

---

## DL-16 | 2026-12-01 | APPROVED (next milestone)
### Replace the Gemini API with team-trained models

**Decision (owner)**: Do not depend on the Gemini API. The AI/ML members train their own models:
- **Triage**: a classifier trained on a public symptom dataset (licence to be checked) plus synthetic data,
  predicting urgency and the right specialty. Red-flag rules stay deterministic and run before the model.
- **Prescriptions**: open-source Tesseract OCR reads the text; a trained parser extracts medicine, dosage, frequency and
  duration, with a confidence per line (keeps the M5 review and verification workflow unchanged).
- **Runtime**: trained in Python (scikit-learn), exported to ONNX, executed inside the Spring Boot backend with
  ONNX Runtime, behind the existing provider interfaces. No separate Python service.
- **Data**: public dataset plus synthetic data only; no real patient data.
- The Gemini provider stays in the code until its replacement is tested, then is removed.

---

## DL-17 | 2026-12-01 | IMPLEMENTED (M7) — review requested
### Triage interview and model runtime

**Decisions**:
- Red-flag rules (`red-flags.json`, 7 rules, 9 screening questions) are asked first and override the model.
- The chatbot never returns SELF_CARE: the least urgent answer is "book a doctor's appointment".
- The interview asks 12-25 questions; after 12 it stops once the probability of anything more urgent than the
  current answer is below 1%.
- Only urgency, specialty, red-flag reason and the disclaimer are shown; the predicted condition is never stored or shown.
- ONNX Runtime pinned to 1.17.3: newer Windows builds crash with the msvcp140 the JDK ships (see PROGRESS M7).
- Sex is F/M only, a limitation of the DDXPlus training data, stated on the page.

---

## Resolved Decisions

*(None yet — all are awaiting initial approval.)*

---

## Decision Template

```
## DL-{n} | {Date} | {Status: AWAITING APPROVAL / APPROVED / REJECTED}
### Short Title

**Options**: ...
**Recommendation**: ...
**Decision**: {filled in after approval}
**Decided by**: Ayush Singh
**Rationale**: ...
```
