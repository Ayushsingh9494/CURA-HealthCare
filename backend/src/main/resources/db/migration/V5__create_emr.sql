-- ============================================================
-- V5 — Electronic medical records and attachments
-- Milestone 4 (EMR). All data in CURA is synthetic.
-- ============================================================

-- ── Medical records ────────────────────────────────────────
CREATE TABLE medical_records (
    id               BIGSERIAL     PRIMARY KEY,
    patient_id       BIGINT        NOT NULL REFERENCES users(id),
    doctor_id        BIGINT        REFERENCES doctors(id),
    appointment_id   BIGINT        REFERENCES appointments(id),
    title            VARCHAR(200)  NOT NULL,
    diagnosis        TEXT,
    clinical_notes   TEXT,
    follow_up_date   DATE,
    is_confidential  BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE  medical_records                 IS 'Clinical record written by a doctor for a patient (synthetic data only)';
COMMENT ON COLUMN medical_records.is_confidential IS 'When true, only the patient and the authoring doctor may read the record';

CREATE INDEX idx_records_patient_id     ON medical_records(patient_id);
CREATE INDEX idx_records_doctor_id      ON medical_records(doctor_id);
CREATE INDEX idx_records_appointment_id ON medical_records(appointment_id);

-- ── Attachments (files live on disk; this table holds metadata) ──
CREATE TABLE record_attachments (
    id                 BIGSERIAL     PRIMARY KEY,
    record_id          BIGINT        NOT NULL REFERENCES medical_records(id) ON DELETE CASCADE,
    original_filename  VARCHAR(255)  NOT NULL,
    stored_filename    VARCHAR(255)  NOT NULL,
    file_path          VARCHAR(500)  NOT NULL UNIQUE,
    content_type       VARCHAR(100)  NOT NULL,
    file_size_bytes    BIGINT        NOT NULL CHECK (file_size_bytes > 0),
    attachment_type    VARCHAR(50)   NOT NULL DEFAULT 'OTHER'
                           CHECK (attachment_type IN ('LAB_REPORT', 'IMAGING', 'OTHER')),
    uploaded_by        BIGINT        NOT NULL REFERENCES users(id),
    uploaded_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

COMMENT ON COLUMN record_attachments.file_path IS 'Storage key relative to cura.file-storage.upload-dir; never a client-supplied path';

CREATE INDEX idx_attachments_record_id   ON record_attachments(record_id);
CREATE INDEX idx_attachments_uploaded_by ON record_attachments(uploaded_by);
