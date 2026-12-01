-- ============================================================
-- V9 — AI-assisted triage sessions
-- Milestone 7. The model is team-trained (ml/, DDXPlus synthetic data, CC BY 4.0) and runs inside the backend.
-- The predicted condition is never stored or shown: only urgency, specialty and any red flag.
-- ============================================================

CREATE TABLE triage_sessions (
    id                BIGSERIAL     PRIMARY KEY,
    patient_id        BIGINT        NOT NULL REFERENCES users(id),
    age               INTEGER       NOT NULL CHECK (age BETWEEN 0 AND 120),
    sex               VARCHAR(1)    NOT NULL CHECK (sex IN ('F', 'M')),
    complaint_code    VARCHAR(20)   NOT NULL,
    answers           TEXT          NOT NULL DEFAULT '{}',   -- JSON object: question code -> true/false, in order asked
    status            VARCHAR(20)   NOT NULL DEFAULT 'IN_PROGRESS'
                          CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),
    urgency           VARCHAR(20)   CHECK (urgency IN ('EMERGENCY', 'URGENT', 'SEE_DOCTOR')),
    specialty         VARCHAR(100),
    red_flag_rule     VARCHAR(10),
    model_version     VARCHAR(40)   NOT NULL,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    completed_at      TIMESTAMPTZ,
    CONSTRAINT chk_triage_result CHECK (status = 'IN_PROGRESS' OR urgency IS NOT NULL)
);

COMMENT ON COLUMN triage_sessions.red_flag_rule IS 'Id of the deterministic red-flag rule that forced EMERGENCY, if any (red-flags.json)';

CREATE INDEX idx_triage_patient_created ON triage_sessions(patient_id, created_at DESC);
