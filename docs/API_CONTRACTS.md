# CURA — API Contracts

**Base URL**: `http://localhost:8080/api/v1`
**Auth**: Bearer JWT in `Authorization` header for all protected endpoints.
**Content-Type**: `application/json` (multipart/form-data for file uploads).

All responses follow this envelope:
```json
{
  "success": true,
  "data": { ... },
  "message": "OK",
  "timestamp": "2026-10-26T00:00:00Z"
}
```

Errors:
```json
{
  "success": false,
  "error": "RESOURCE_NOT_FOUND",
  "message": "Doctor with id 99 not found",
  "timestamp": "2026-10-26T00:00:00Z"
}
```

---

## Auth Endpoints

| Method | Path | Auth Required | Roles | Description |
|--------|------|:---:|-------|-------------|
| POST | `/auth/register` | ✗ | — | Register new account |
| POST | `/auth/login` | ✗ | — | Login, receive access + refresh tokens |
| POST | `/auth/refresh` | ✗ | — | Exchange refresh token for new access token |
| POST | `/auth/logout` | ✓ | Any | Revoke refresh token |
| GET  | `/auth/me` | ✓ | Any | Get current user info |

### POST /auth/register
Request:
```json
{
  "email": "patient@example.com",
  "password": "StrongP@ss1",
  "role": "PATIENT",
  "firstName": "Priya",
  "lastName": "Sharma",
  "phone": "+919876543210"
}
```
Response `201`:
```json
{
  "userId": 1,
  "email": "patient@example.com",
  "role": "PATIENT",
  "accessToken": "eyJ...",
  "refreshToken": "eyJ..."
}
```

### POST /auth/login
Request: `{ "email": "...", "password": "..." }`
Response `200`: Same as register response.

---

## User / Profile Endpoints

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| GET  | `/users/profile` | ✓ | Any | Get own profile |
| PUT  | `/users/profile` | ✓ | Any | Update own profile |
| GET  | `/users/{id}/profile` | ✓ | ADMIN | Get any user's profile |

---

## Doctor Endpoints

| Method | Path | Auth | Roles | Status | Description |
|--------|------|:---:|-------|--------|-------------|
| GET  | `/doctors` | ✓ | Any | Implemented (M3) | List doctors (filterable) |
| GET  | `/doctors/{id}` | ✓ | Any | Implemented (M3) | Get doctor detail |
| GET  | `/doctors/{id}/slots` | ✓ | Any | Implemented (M3) | Unbooked slots that have not started, earliest first |
| GET  | `/hospitals` | ✓ | Any | Implemented (M3) | List hospitals (alphabetical) |
| GET  | `/doctors/me/slots` | ✓ | DOCTOR | Implemented (M3) | Own upcoming slots, booked and open |
| POST | `/doctors/me/slots` | ✓ | DOCTOR | Implemented (M3) | Publish consecutive availability slots |
| DELETE | `/doctors/me/slots/{slotId}` | ✓ | DOCTOR (owner) | Implemented (M3) | Remove an open slot with no appointment history |
| PUT  | `/doctors/{id}` | ✓ | DOCTOR, ADMIN | Planned | Update doctor profile |

### GET /doctors — Query Params (all optional)
| Param | Type | Example | Description |
|-------|------|---------|-------------|
| `name` | string (max 100) | `mehta` | Case-insensitive substring of "First Last" |
| `specialization` | string (max 100) | `Cardiology` | Case-insensitive exact match |
| `hospitalId` | long (> 0) | `2` | Filter by hospital |
| `video` | boolean | `true` | Filter by video-consultation support |
| `available` | boolean | `true` | Filter by "accepting bookings" |

Pagination is not implemented yet (directory is small); results are sorted by specialization, then id.

Doctor object:
```json
{ "id": 1, "userId": 2, "firstName": "Arjun", "lastName": "Mehta", "fullName": "Dr. Arjun Mehta",
  "specialization": "Cardiology", "yearsOfExperience": 14, "consultationFee": 1200.00, "bio": "...",
  "medicalLicenseNo": "SYN-CARD-0001", "acceptsVideoConsultation": true, "available": true,
  "hospital": { "id": 3, "name": "...", "address": "...", "latitude": 28.627, "longitude": 77.3727,
                "phone": "...", "email": "...", "emergencyCapable": true } }
```

Slot object: `{ "id": 127, "doctorId": 1, "startTime": "2026-12-01T04:30:00Z", "endTime": "...", "slotType": "IN_PERSON|VIDEO", "booked": false }`

---

## Appointment Endpoints

| Method | Path | Auth | Roles | Status | Description |
|--------|------|:---:|-------|--------|-------------|
| GET  | `/appointments` | ✓ | PATIENT, DOCTOR | Implemented (M3) | Patient: own bookings. Doctor: own schedule |
| POST | `/appointments` | ✓ | PATIENT | Implemented (M3) | Book an appointment (conflict-safe) |
| GET  | `/appointments/{id}` | ✓ | PATIENT, DOCTOR (participant only) | Implemented (M3) | Get appointment detail |
| PUT  | `/appointments/{id}/cancel` | ✓ | PATIENT, DOCTOR (participant only) | Implemented (M3) | Cancel and free the slot |
| PUT  | `/appointments/{id}/status` | ✓ | DOCTOR (own appointment) | Implemented (M3) | Confirm / complete / no-show, optional doctor notes |

### POST /appointments
Request (doctor and appointment type are derived from the slot server-side, never trusted from the client):
```json
{ "slotId": 17, "reason": "Chest pain follow-up", "patientNotes": "optional, max 2000 chars" }
```
Responses:
- `201` — Appointment object, `status = PENDING`. VIDEO slots get a simulated `videoRoomId` (`sim-room-...`).
- `400` — `VALIDATION_FAILED` (missing/invalid `slotId`, oversize text)
- `403` — caller is not a PATIENT
- `404` — slot does not exist
- `409` — `CONFLICT`: slot already booked (including losing a concurrent race)
- `422` — slot already started, or doctor not accepting bookings

### PUT /appointments/{id}/cancel
- `200` — Appointment object with `status = CANCELLED`; the slot is released (`is_booked = false`) and can be booked again.
- `403` — caller is neither the appointment's patient nor its doctor
- `404` — appointment does not exist
- `422` — appointment is already CANCELLED / COMPLETED / NO_SHOW

### PUT /appointments/{id}/status (doctor only)
```json
{ "status": "CONFIRMED", "doctorNotes": "optional, max 2000 chars" }
```
Allowed transitions (cancellation uses `/cancel` because it frees the slot):

| From | To | When |
|------|----|------|
| PENDING | CONFIRMED | before the slot ends |
| PENDING, CONFIRMED | COMPLETED, NO_SHOW | once the slot has started |

- `200` — updated Appointment object
- `400` — missing or unknown `status`
- `403` — caller is not this appointment's doctor
- `404` — appointment does not exist
- `422` — transition not allowed (wrong current status, too early/late, or target PENDING/CANCELLED)

### POST /doctors/me/slots (doctor only)
```json
{ "startTime": "2026-12-10T04:30:00Z", "durationMinutes": 30, "count": 4, "slotType": "IN_PERSON" }
```
Creates `count` back-to-back slots (`durationMinutes` 10–120, `count` 1–16). All-or-nothing.
- `201` — list of created Slot objects
- `400` — validation failure
- `409` — the window overlaps one of the doctor's existing slots
- `422` — start not in the future, more than 90 days ahead, or VIDEO when the doctor does not offer video

### DELETE /doctors/me/slots/{slotId} (doctor only)
- `200` — slot removed
- `403` — slot belongs to another doctor
- `409` — slot is booked, or has appointment history (a cancelled booking) and is kept for record integrity

Appointment object:
```json
{ "id": 1, "patientId": 7, "patientName": "Priya Sharma", "doctorId": 1, "doctorName": "Dr. Arjun Mehta",
  "specialization": "Cardiology", "hospitalName": "...", "slotId": 127,
  "startTime": "2026-12-01T04:30:00Z", "endTime": "2026-12-01T05:00:00Z",
  "appointmentType": "IN_PERSON", "status": "PENDING", "reason": "...", "patientNotes": null,
  "doctorNotes": null, "videoRoomId": null, "createdAt": "...", "updatedAt": "..." }
```

---

## Medical Records Endpoints

All record endpoints are **Implemented (M4)**. Every call is written to `audit_logs` (SUCCESS or DENIED).

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| GET  | `/records` | ✓ | PATIENT (own), DOCTOR | Patient: own records. Doctor: records they wrote; `?patientId=` for a patient's history (needs a CONFIRMED/COMPLETED appointment) |
| POST | `/records` | ✓ | DOCTOR | Create a record for one of the doctor's CONFIRMED/COMPLETED appointments |
| GET  | `/records/{id}` | ✓ | Owner patient, authoring/treating DOCTOR, ADMIN (non-confidential) | Get record |
| PUT  | `/records/{id}` | ✓ | Authoring DOCTOR | Replace editable fields |
| POST | `/records/{id}/attachments` | ✓ | Owner PATIENT, authoring DOCTOR | Upload file (`multipart/form-data`) |
| GET  | `/records/{id}/attachments` | ✓ | Anyone who can read the record | List attachments |
| GET  | `/records/attachments/{attachmentId}/download` | ✓ | Anyone who can read the record | Stream file |

### POST /records
```json
{ "appointmentId": 42, "title": "Cardiology follow-up", "diagnosis": "optional, max 2000",
  "clinicalNotes": "optional, max 10000", "followUpDate": "2026-12-20", "confidential": false }
```
Patient and doctor are derived from the appointment. `201` record · `400` validation · `403` not the appointment's
doctor / not a DOCTOR · `404` appointment missing · `422` appointment not CONFIRMED or COMPLETED.

`PUT /records/{id}` takes the same body without `appointmentId`.

Record object:
```json
{ "id": 3, "patientId": 13, "patientName": "Asha Smoke", "doctorId": 4, "doctorUserId": 6,
  "doctorName": "Dr. Arjun Mehta", "specialization": "Cardiology", "appointmentId": 6,
  "appointmentTime": "2026-12-01T04:30:00Z", "title": "...", "diagnosis": "...", "clinicalNotes": null,
  "followUpDate": "2026-12-20", "confidential": false, "attachmentCount": 1, "createdAt": "...", "updatedAt": "..." }
```

### POST /records/{id}/attachments
Multipart fields: `file` (required), `attachmentType` = `LAB_REPORT` | `IMAGING` | `OTHER` (default `OTHER`).
Only PDF, PNG and JPEG up to 10 MB; the type is verified from the file's leading bytes and must match the declared type.
- `201` — attachment metadata (`id, recordId, originalFilename, contentType, fileSizeBytes, attachmentType,
  uploadedById, uploadedByName, uploadedAt`); the storage path is never returned
- `400` — no `file` part · `403` — not the owner patient or authoring doctor · `415` — not multipart
- `422` — empty, too large, disallowed type, or content does not match the declared type

### GET /records/attachments/{attachmentId}/download
`200` with the original `Content-Type`, `Content-Disposition: attachment; filename*=UTF-8''...` and
`Cache-Control: no-store`. `403` if the caller cannot read the record, `404` if missing.

---

## Prescription Endpoints

All prescription endpoints are **Implemented (M5)** and audited. "Record doctor" = the doctor who wrote the record.

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| POST | `/prescriptions` | ✓ | Record doctor | Multipart: `recordId`, optional `notes`, optional `image` (PDF/PNG/JPEG ≤ 10 MB, stored once) |
| GET  | `/prescriptions` | ✓ | PATIENT, DOCTOR, ADMIN | `?recordId=` for a record (anyone who can read it); without it a patient's own / a doctor's prescriptions |
| GET  | `/prescriptions/{id}` | ✓ | Readers of the record | Includes items; patients get `itemsHidden=true` until VERIFIED |
| GET  | `/prescriptions/{id}/image` | ✓ | Readers of the record | Original image, `inline`, `no-store` |
| POST | `/prescriptions/{id}/ocr` | ✓ | Record doctor | Run OCR (only when NOT_REQUESTED or FAILED) |
| POST | `/prescriptions/{id}/items` | ✓ | Record doctor | Add a manual line (counts as reviewed) |
| PUT  | `/prescriptions/{id}/items/{itemId}` | ✓ | Record doctor | Correct / confirm / exclude a line; marks it reviewed |
| PUT  | `/prescriptions/{id}/verify` | ✓ | Record doctor | `{ "status": "VERIFIED" | "FLAGGED", "notes": "..." }` |

The planned `GET /prescriptions/{id}/items` is folded into `GET /prescriptions/{id}`.

### POST /prescriptions/{id}/ocr
- `200` with `ocrStatus = COMPLETED` and proposed items (`source=OCR`, `confidence` 0–100, `confidenceFlagged` when below
  `cura.ai.ocr.confidence-threshold`, default 0.75), **or** `200` with `ocrStatus = FAILED` and a safe `ocrError`
  (provider failures are a normal outcome the doctor can retry, not an HTTP error)
- `403` not the record doctor · `409` OCR already running · `422` no image, OCR already completed, or VERIFIED

### PUT /prescriptions/{id}/verify
- `VERIFIED`: requires ≥ 1 included line and no unreviewed low-confidence line; locks the prescription
- `FLAGGED`: requires `notes`; prescription stays editable
- `422` with a message such as `"Review 1 low-confidence item before verifying"` when not allowed

Item object: `id, medicineName, genericName, dosage, frequency, duration, instructions, source (OCR|MANUAL),
confidence, confidenceFlagged, extractedText (immutable OCR snapshot), reviewed, excluded, reviewedByName, reviewedAt`.

---

## Medication Reminder Endpoints

All reminder and notification endpoints are **Implemented (M6)**.

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| GET  | `/reminders` | ✓ | PATIENT | Own reminders, active first, with `nextDueAt` and `lastSentAt` |
| POST | `/reminders` | ✓ | PATIENT | Create (standalone, or from a line on own VERIFIED prescription) |
| PUT  | `/reminders/{id}` | ✓ | Owner | Update schedule, text and `active`; a prescription link cannot change |
| DELETE | `/reminders/{id}` | ✓ | Owner | Deactivate (kept for history) |
| GET  | `/notifications` | ✓ | Any | Own in-app notifications, newest first (max 50) |
| GET  | `/notifications/unread-count` | ✓ | Any | `{ "count": n }` |
| PUT  | `/notifications/{id}/read` | ✓ | Owner | Mark one read (idempotent) |
| PUT  | `/notifications/read-all` | ✓ | Any | Mark all own notifications read |

### POST /reminders
```json
{ "prescriptionItemId": 30, "medicineName": "Vitamin D", "dosage": "1 tablet", "instructions": "after food",
  "reminderTime": "21:30", "daysOfWeek": ["MONDAY", "THURSDAY"], "timezone": "Asia/Kolkata",
  "startDate": "2026-12-02", "endDate": null }
```
`reminderTime` is required. Either `prescriptionItemId` (name and dosage copied from the verified line) or
`medicineName`. Empty `daysOfWeek` = every day; `timezone` defaults to Asia/Kolkata; `startDate` to today in that zone.
- `201` reminder · `400` validation (missing time, unknown weekday) · `403` another patient's prescription or reminder
- `404` prescription line missing · `422` prescription not VERIFIED, line excluded, unknown zone, end before start

---

## Triage Endpoints

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| POST | `/triage/sessions` | ✓ | PATIENT | Submit symptom intake and run triage |
| GET  | `/triage/sessions/{id}` | ✓ | Owner, DOCTOR, ADMIN | Get triage session result |
| GET  | `/triage/sessions` | ✓ | PATIENT (own), ADMIN | List triage sessions |

**As implemented (M7)** — team-trained model, PATIENT only, every call audited:

| Method | Path | Description |
|--------|------|-------------|
| GET  | `/triage/complaints` | The 30 most common main complaints `{code, text}` |
| POST | `/triage/sessions` | `{ "age": 34, "sex": "F", "complaintCode": "E_201" }` -> session with the first question (201) |
| POST | `/triage/sessions/{id}/answers` | `{ "questionCode": "E_159", "answer": false }` -> next question or the result; 409 if not the current question; 422 if completed |
| GET  | `/triage/sessions/{id}` | One own session |
| GET  | `/triage/sessions` | Own 20 most recent sessions |

A session has either `question {code, text, number, screening}` or `result {urgency (EMERGENCY / URGENT / SEE_DOCTOR),
headline, advice, specialty, redFlag, disclaimer, modelVersion}`. The predicted condition is never returned.
`disclaimer` is always "This is AI-assisted guidance and NOT a validated medical diagnosis."

### POST /triage/sessions (originally planned shape)
Request:
```json
{
  "symptoms": [
    { "name": "chest_pain", "severity": "HIGH", "durationHours": 2 },
    { "name": "shortness_of_breath", "severity": "MODERATE", "durationHours": 2 }
  ],
  "patientAge": 52,
  "knownConditions": ["hypertension"],
  "requestAiGuidance": true
}
```
Response `200`:
```json
{
  "sessionId": 7,
  "severity": "EMERGENCY",
  "redFlagsTriggered": ["CHEST_PAIN_ACUTE", "BREATHING_DIFFICULTY"],
  "deterministicOutcome": "Call emergency services immediately",
  "recommendation": "EMERGENCY",
  "aiGuidance": null,
  "aiDisclaimer": "This is AI-assisted guidance and NOT a validated medical diagnosis.",
  "note": "Red flags detected — AI guidance suppressed in favour of emergency escalation."
}
```

---

## Emergency Endpoints

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| POST | `/emergency/sos` | ✓ | PATIENT | Trigger SOS |
| GET  | `/emergency/{id}` | ✓ | Owner, RESPONDER, ADMIN | Get emergency status |
| PUT  | `/emergency/{id}/location` | ✓ | Owner PATIENT | Update patient location |
| PUT  | `/emergency/{id}/cancel` | ✓ | Owner PATIENT | Cancel SOS |
| GET  | `/emergency/active` | ✓ | ADMIN | List all active emergencies |

### POST /emergency/sos
Request:
```json
{
  "latitude": 28.6139,
  "longitude": 77.2090,
  "description": "Unconscious person",
  "isSimulated": true
}
```
Response `201`:
```json
{
  "emergencyId": 12,
  "status": "ACTIVE",
  "isSimulated": true,
  "message": "Emergency recorded. Searching for nearby responders.",
  "disclaimer": "This is a simulated emergency. No real emergency services have been notified."
}
```

## Responder Endpoints

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| GET  | `/responders/nearby` | ✓ | ADMIN | Find nearby available responders |
| PUT  | `/responders/location` | ✓ | RESPONDER | Update own location |
| PUT  | `/responders/status` | ✓ | RESPONDER | Update own status |
| GET  | `/responders/assignments` | ✓ | RESPONDER | View own assignments |
| PUT  | `/responders/assignments/{id}/status` | ✓ | RESPONDER | Update assignment status |

---

## Admin Endpoints

| Method | Path | Auth | Roles | Description |
|--------|------|:---:|-------|-------------|
| GET  | `/admin/users` | ✓ | ADMIN | List all users |
| PUT  | `/admin/users/{id}/deactivate` | ✓ | ADMIN | Deactivate user |
| POST | `/admin/hospitals` | ✓ | ADMIN | Create hospital |
| GET  | `/admin/hospitals` | ✓ | ADMIN | List hospitals |
| GET  | `/admin/audit-logs` | ✓ | ADMIN | View audit logs |

---

## HTTP Status Code Usage

| Code | Meaning in CURA |
|------|----------------|
| 200 | Successful GET, PUT |
| 201 | Successful POST (resource created) |
| 204 | Successful DELETE (no body) |
| 400 | Validation failure — body has field-level errors |
| 401 | Missing or invalid JWT |
| 403 | Valid JWT but insufficient role/ownership |
| 404 | Resource does not exist |
| 409 | Conflict (e.g. slot already booked, email already registered) |
| 415 | Unsupported `Content-Type` (e.g. JSON sent to a multipart endpoint) |
| 422 | Business rule violation (e.g. cancelling an already-completed appointment) |
| 500 | Unexpected server error — never leaks stack trace |

---

*This document is updated after each milestone. Last updated: Milestone 0 (pre-implementation).*
