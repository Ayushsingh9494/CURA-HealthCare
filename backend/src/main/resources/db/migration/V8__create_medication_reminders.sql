-- ============================================================
-- V8 — Medication reminders, delivery log and in-app notifications
-- Milestone 6. All data is synthetic.
-- ============================================================

-- ── In-app notifications (what the mock provider delivers to) ──
CREATE TABLE notifications (
    id          BIGSERIAL     PRIMARY KEY,
    user_id     BIGINT        NOT NULL REFERENCES users(id),
    type        VARCHAR(50)   NOT NULL CHECK (type IN ('MEDICATION_REMINDER')),
    title       VARCHAR(200)  NOT NULL,
    body        VARCHAR(1000) NOT NULL,
    link        VARCHAR(255),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    read_at     TIMESTAMPTZ
);

CREATE INDEX idx_notifications_user_created ON notifications(user_id, created_at DESC);
CREATE INDEX idx_notifications_user_unread  ON notifications(user_id) WHERE read_at IS NULL;

-- ── Reminders ──────────────────────────────────────────────
CREATE TABLE medication_reminders (
    id                    BIGSERIAL     PRIMARY KEY,
    patient_id            BIGINT        NOT NULL REFERENCES users(id),
    prescription_item_id  BIGINT        REFERENCES prescription_items(id),
    medicine_name         VARCHAR(255)  NOT NULL,
    dosage                VARCHAR(100),
    instructions          VARCHAR(500),
    reminder_minute       INTEGER       NOT NULL CHECK (reminder_minute BETWEEN 0 AND 1439),
    days_of_week          VARCHAR(27),             -- e.g. 'MON,WED,FRI'; NULL = every day
    timezone              VARCHAR(64)   NOT NULL DEFAULT 'Asia/Kolkata',
    start_date            DATE          NOT NULL,
    end_date              DATE,
    is_active             BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_reminder_dates CHECK (end_date IS NULL OR end_date >= start_date)
);

COMMENT ON COLUMN medication_reminders.prescription_item_id IS 'Optional link to a line on a VERIFIED prescription; NULL for standalone reminders';
COMMENT ON COLUMN medication_reminders.reminder_minute      IS 'Local wall-clock time as minutes after midnight (e.g. 21:30 = 1290); an integer, so no JDBC time-zone conversion can shift it';
COMMENT ON COLUMN medication_reminders.timezone             IS 'IANA zone in which reminder_minute / days_of_week / dates are interpreted';

CREATE INDEX idx_reminders_patient_id ON medication_reminders(patient_id);
CREATE INDEX idx_reminders_active     ON medication_reminders(is_active, end_date);
CREATE INDEX idx_reminders_item_id    ON medication_reminders(prescription_item_id);

-- ── Delivery log: one row per (reminder, occurrence) ───────
CREATE TABLE reminder_deliveries (
    id               BIGSERIAL     PRIMARY KEY,
    reminder_id      BIGINT        NOT NULL REFERENCES medication_reminders(id) ON DELETE CASCADE,
    scheduled_for    TIMESTAMPTZ   NOT NULL,
    status           VARCHAR(20)   NOT NULL CHECK (status IN ('SENDING', 'SENT', 'FAILED')),
    provider         VARCHAR(50),
    error            VARCHAR(500),
    notification_id  BIGINT        REFERENCES notifications(id),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    sent_at          TIMESTAMPTZ,
    -- The scheduler claims an occurrence by inserting this row first; a second claim (restart, second
    -- instance, overlapping run) violates the constraint, so a reminder never fires twice for one occurrence.
    CONSTRAINT uq_delivery_occurrence UNIQUE (reminder_id, scheduled_for)
);

CREATE INDEX idx_deliveries_reminder_id ON reminder_deliveries(reminder_id);
