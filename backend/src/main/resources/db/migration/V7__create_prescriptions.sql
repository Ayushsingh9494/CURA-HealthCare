-- ============================================================
-- V7 — Prescriptions, OCR extraction and doctor verification
-- Milestone 5. All data is synthetic.
--
-- Safety rules enforced here:
--   * The original prescription image path can never be changed once stored (trigger below).
--   * OCR output is only a proposal: items stay unverified until a doctor verifies the prescription.
--   * Each OCR item keeps an immutable snapshot of what was extracted (extracted_text).
-- ============================================================

CREATE TABLE prescriptions (
    id                   BIGSERIAL     PRIMARY KEY,
    record_id            BIGINT        NOT NULL REFERENCES medical_records(id),
    created_by           BIGINT        NOT NULL REFERENCES users(id),
    original_image_path  VARCHAR(500)  UNIQUE,
    original_filename    VARCHAR(255),
    image_content_type   VARCHAR(100),
    image_size_bytes     BIGINT,
    notes                TEXT,
    ocr_status           VARCHAR(30)   NOT NULL DEFAULT 'NOT_REQUESTED'
                             CHECK (ocr_status IN ('NOT_REQUESTED', 'PROCESSING', 'COMPLETED', 'FAILED')),
    ocr_provider         VARCHAR(50),
    ocr_confidence       NUMERIC(5, 2) CHECK (ocr_confidence BETWEEN 0 AND 100),
    ocr_raw_text         TEXT,
    ocr_error            VARCHAR(500),
    ocr_completed_at     TIMESTAMPTZ,
    verification_status  VARCHAR(30)   NOT NULL DEFAULT 'UNVERIFIED'
                             CHECK (verification_status IN ('UNVERIFIED', 'VERIFIED', 'FLAGGED')),
    verified_by          BIGINT        REFERENCES users(id),
    verified_at          TIMESTAMPTZ,
    verification_notes   TEXT,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_image_fields CHECK (
        (original_image_path IS NULL AND original_filename IS NULL AND image_content_type IS NULL)
        OR (original_image_path IS NOT NULL AND original_filename IS NOT NULL AND image_content_type IS NOT NULL)),
    CONSTRAINT chk_verified_fields CHECK (
        verification_status = 'UNVERIFIED' OR (verified_by IS NOT NULL AND verified_at IS NOT NULL))
);

COMMENT ON COLUMN prescriptions.original_image_path IS 'Storage key of the original image; immutable once set (trg_prescription_image_immutable)';

CREATE INDEX idx_prescriptions_record_id  ON prescriptions(record_id);
CREATE INDEX idx_prescriptions_created_by ON prescriptions(created_by);

-- The original image must never be replaced or detached.
CREATE FUNCTION prevent_prescription_image_change() RETURNS trigger AS $$
BEGIN
    IF OLD.original_image_path IS NOT NULL
       AND NEW.original_image_path IS DISTINCT FROM OLD.original_image_path THEN
        RAISE EXCEPTION 'prescriptions.original_image_path is immutable (prescription %)', OLD.id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prescription_image_immutable
    BEFORE UPDATE ON prescriptions
    FOR EACH ROW EXECUTE FUNCTION prevent_prescription_image_change();

CREATE TABLE prescription_items (
    id                     BIGSERIAL     PRIMARY KEY,
    prescription_id        BIGINT        NOT NULL REFERENCES prescriptions(id) ON DELETE CASCADE,
    medicine_name          VARCHAR(255)  NOT NULL,
    generic_name           VARCHAR(255),
    dosage                 VARCHAR(100),
    frequency              VARCHAR(100),
    duration               VARCHAR(100),
    instructions           TEXT,
    source                 VARCHAR(10)   NOT NULL CHECK (source IN ('OCR', 'MANUAL')),
    confidence             NUMERIC(5, 2) CHECK (confidence BETWEEN 0 AND 100),
    is_confidence_flagged  BOOLEAN       NOT NULL DEFAULT FALSE,
    extracted_text         TEXT,
    is_reviewed            BOOLEAN       NOT NULL DEFAULT FALSE,
    is_excluded            BOOLEAN       NOT NULL DEFAULT FALSE,
    reviewed_by            BIGINT        REFERENCES users(id),
    reviewed_at            TIMESTAMPTZ,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

COMMENT ON COLUMN prescription_items.extracted_text        IS 'Immutable snapshot of what OCR extracted for this line; corrections never overwrite it';
COMMENT ON COLUMN prescription_items.is_confidence_flagged IS 'OCR confidence below the threshold; must be reviewed before the prescription can be VERIFIED';
COMMENT ON COLUMN prescription_items.is_excluded           IS 'Doctor rejected this line (e.g. OCR misread); kept for history, not part of the verified list';

CREATE INDEX idx_presc_items_prescription_id ON prescription_items(prescription_id);
