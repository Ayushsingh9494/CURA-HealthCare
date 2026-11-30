-- ============================================================
-- V3 — Availability slots and appointments
-- Milestone 3 (appointments)
-- ============================================================

-- ── Availability slots ─────────────────────────────────────
CREATE TABLE availability_slots (
    id          BIGSERIAL    PRIMARY KEY,
    doctor_id   BIGINT       NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
    start_time  TIMESTAMPTZ  NOT NULL,
    end_time    TIMESTAMPTZ  NOT NULL,
    slot_type   VARCHAR(20)  NOT NULL DEFAULT 'IN_PERSON'
                    CHECK (slot_type IN ('IN_PERSON', 'VIDEO')),
    is_booked   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_slot_times CHECK (end_time > start_time),
    CONSTRAINT uq_slot_doctor_start UNIQUE (doctor_id, start_time)
);

COMMENT ON TABLE  availability_slots           IS 'Bookable time windows published by doctors';
COMMENT ON COLUMN availability_slots.is_booked IS 'Set atomically under SELECT ... FOR UPDATE when an appointment is booked';

CREATE INDEX idx_slots_doctor_id  ON availability_slots(doctor_id);
CREATE INDEX idx_slots_start_time ON availability_slots(start_time);

-- ── Appointments ───────────────────────────────────────────
CREATE TABLE appointments (
    id                BIGSERIAL    PRIMARY KEY,
    patient_id        BIGINT       NOT NULL REFERENCES users(id),
    doctor_id         BIGINT       NOT NULL REFERENCES doctors(id),
    slot_id           BIGINT       NOT NULL REFERENCES availability_slots(id),
    appointment_type  VARCHAR(20)  NOT NULL
                          CHECK (appointment_type IN ('IN_PERSON', 'VIDEO')),
    status            VARCHAR(30)  NOT NULL DEFAULT 'PENDING'
                          CHECK (status IN
                              ('PENDING', 'CONFIRMED', 'CANCELLED', 'COMPLETED', 'NO_SHOW')),
    reason            TEXT,
    patient_notes     TEXT,
    doctor_notes      TEXT,
    video_room_id     VARCHAR(255),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE appointments IS 'Patient bookings against a doctor availability slot';

-- A slot may hold at most ONE non-cancelled appointment.
-- This is a partial unique index rather than a plain UNIQUE(slot_id) so that a slot
-- freed by cancellation can be booked again, while the database still guarantees
-- no double booking even if application-level locking were bypassed.
CREATE UNIQUE INDEX uq_appointments_active_slot
    ON appointments(slot_id)
    WHERE status <> 'CANCELLED';

CREATE INDEX idx_appointments_patient_id ON appointments(patient_id);
CREATE INDEX idx_appointments_doctor_id  ON appointments(doctor_id);
CREATE INDEX idx_appointments_slot_id    ON appointments(slot_id);
CREATE INDEX idx_appointments_status     ON appointments(status);

-- ── Seed: availability slots (synthetic) ───────────────────
-- For each seeded doctor: 6 x 30-minute slots per day (10:00–13:00 IST = 04:30–07:30 UTC)
-- for the 7 days following the date this migration runs.
-- Doctors who accept video consultations get alternating IN_PERSON / VIDEO slots.
INSERT INTO availability_slots (doctor_id, start_time, end_time, slot_type)
SELECT d.id,
       base.slot_start,
       base.slot_start + INTERVAL '30 minutes',
       CASE WHEN d.accepts_video_consultation AND s.slot_idx % 2 = 1
            THEN 'VIDEO' ELSE 'IN_PERSON' END
FROM doctors d
CROSS JOIN generate_series(1, 7) AS day(day_offset)
CROSS JOIN generate_series(0, 5) AS s(slot_idx)
CROSS JOIN LATERAL (
    SELECT (date_trunc('day', NOW() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC')
           + make_interval(days => day.day_offset)
           + INTERVAL '4 hours 30 minutes'
           + make_interval(mins => s.slot_idx * 30) AS slot_start
) AS base;
