-- ============================================================
-- V2 — Hospitals and doctors
-- Milestone 3 (doctor directory)
--
-- NOTE: hospital location is stored as plain latitude/longitude columns for now.
-- PostGIS geography columns are deferred to the emergency module (M8).
-- All seed data below is SYNTHETIC — names, licences and contacts are fictional.
-- ============================================================

-- ── Hospitals ──────────────────────────────────────────────
CREATE TABLE hospitals (
    id                 BIGSERIAL        PRIMARY KEY,
    name               VARCHAR(255)     NOT NULL,
    address            TEXT             NOT NULL,
    latitude           DOUBLE PRECISION,
    longitude          DOUBLE PRECISION,
    phone              VARCHAR(20),
    email              VARCHAR(255),
    emergency_capable  BOOLEAN          NOT NULL DEFAULT FALSE,
    created_at         TIMESTAMPTZ      NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_hospital_latitude  CHECK (latitude  IS NULL OR latitude  BETWEEN -90  AND 90),
    CONSTRAINT chk_hospital_longitude CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
);

COMMENT ON TABLE hospitals IS 'Hospitals / clinics that doctors are affiliated with';

-- ── Doctors ────────────────────────────────────────────────
CREATE TABLE doctors (
    id                          BIGSERIAL      PRIMARY KEY,
    user_id                     BIGINT         NOT NULL UNIQUE
                                    REFERENCES users(id) ON DELETE CASCADE,
    hospital_id                 BIGINT         REFERENCES hospitals(id) ON DELETE SET NULL,
    medical_license_no          VARCHAR(100)   NOT NULL UNIQUE,
    specialization              VARCHAR(100)   NOT NULL,
    years_of_experience         INTEGER        CHECK (years_of_experience IS NULL OR years_of_experience >= 0),
    consultation_fee            NUMERIC(10, 2) CHECK (consultation_fee IS NULL OR consultation_fee >= 0),
    bio                         TEXT,
    accepts_video_consultation  BOOLEAN        NOT NULL DEFAULT FALSE,
    is_available                BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at                  TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE doctors IS 'Professional profile for users with role DOCTOR (1:1 with users)';

-- ── Indexes ────────────────────────────────────────────────
CREATE INDEX idx_doctors_hospital_id    ON doctors(hospital_id);
CREATE INDEX idx_doctors_specialization ON doctors(specialization);
CREATE INDEX idx_doctors_is_available   ON doctors(is_available);

-- ── Seed: hospitals (synthetic) ────────────────────────────
INSERT INTO hospitals (name, address, latitude, longitude, phone, email, emergency_capable) VALUES
    ('CURA City General Hospital',   '12 Ring Road, Lajpat Nagar, New Delhi 110024',     28.5677, 77.2433, '+911140000001', 'contact@citygeneral.cura.local', TRUE),
    ('Lakeside Multispeciality Clinic', '45 Lake View Avenue, Sector 21, Gurugram 122016', 28.5104, 77.0710, '+911240000002', 'hello@lakeside.cura.local',     FALSE),
    ('Riverbend Heart & Neuro Centre', '7 Riverbend Marg, Noida Sector 62, Noida 201309',  28.6270, 77.3727, '+911200000003', 'care@riverbend.cura.local',     TRUE),
    ('Greenfield Community Health Centre', '88 Station Road, Dwarka Sector 10, New Delhi 110075', 28.5823, 77.0500, '+911140000004', 'info@greenfield.cura.local', FALSE);

-- ── Seed: doctor user accounts (synthetic) ─────────────────
-- Demo password for every seeded doctor: Doctor@1234  (BCrypt, strength 12)
INSERT INTO users (email, password_hash, role, is_active, email_verified) VALUES
    ('dr.arjun.mehta@cura.local',  '$2a$12$K/5SDxwHGqTOH/4vcbt6D.UEUfXdXY5QzsKNY1.sa0zlcMks7l6HO', 'DOCTOR', TRUE, TRUE),
    ('dr.kavya.iyer@cura.local',   '$2a$12$K/5SDxwHGqTOH/4vcbt6D.UEUfXdXY5QzsKNY1.sa0zlcMks7l6HO', 'DOCTOR', TRUE, TRUE),
    ('dr.rohan.kapoor@cura.local', '$2a$12$K/5SDxwHGqTOH/4vcbt6D.UEUfXdXY5QzsKNY1.sa0zlcMks7l6HO', 'DOCTOR', TRUE, TRUE),
    ('dr.sneha.reddy@cura.local',  '$2a$12$K/5SDxwHGqTOH/4vcbt6D.UEUfXdXY5QzsKNY1.sa0zlcMks7l6HO', 'DOCTOR', TRUE, TRUE),
    ('dr.vikram.nair@cura.local',  '$2a$12$K/5SDxwHGqTOH/4vcbt6D.UEUfXdXY5QzsKNY1.sa0zlcMks7l6HO', 'DOCTOR', TRUE, TRUE);

INSERT INTO user_profiles (user_id, first_name, last_name, phone)
SELECT u.id, v.first_name, v.last_name, v.phone
FROM (VALUES
    ('dr.arjun.mehta@cura.local',  'Arjun',  'Mehta',  '+919800000101'),
    ('dr.kavya.iyer@cura.local',   'Kavya',  'Iyer',   '+919800000102'),
    ('dr.rohan.kapoor@cura.local', 'Rohan',  'Kapoor', '+919800000103'),
    ('dr.sneha.reddy@cura.local',  'Sneha',  'Reddy',  '+919800000104'),
    ('dr.vikram.nair@cura.local',  'Vikram', 'Nair',   '+919800000105')
) AS v(email, first_name, last_name, phone)
JOIN users u ON u.email = v.email;

-- ── Seed: doctor profiles (synthetic) ──────────────────────
INSERT INTO doctors (user_id, hospital_id, medical_license_no, specialization,
                     years_of_experience, consultation_fee, bio,
                     accepts_video_consultation, is_available)
SELECT u.id, h.id, v.license, v.specialization, v.years, v.fee, v.bio, v.video, TRUE
FROM (VALUES
    ('dr.arjun.mehta@cura.local',  'Riverbend Heart & Neuro Centre',     'SYN-CARD-0001', 'Cardiology',       14, 1200.00,
        'Interventional cardiologist focused on preventive cardiac care and hypertension management.', TRUE),
    ('dr.kavya.iyer@cura.local',   'Lakeside Multispeciality Clinic',    'SYN-DERM-0002', 'Dermatology',       8,  800.00,
        'Clinical dermatologist with an interest in acne, eczema and teledermatology follow-ups.', TRUE),
    ('dr.rohan.kapoor@cura.local', 'Riverbend Heart & Neuro Centre',     'SYN-NEUR-0003', 'Neurology',        11, 1500.00,
        'Neurologist specialising in migraine, epilepsy and stroke rehabilitation.', FALSE),
    ('dr.sneha.reddy@cura.local',  'CURA City General Hospital',         'SYN-GENM-0004', 'General Medicine',  6,  500.00,
        'Family physician handling acute illness, chronic disease follow-up and preventive check-ups.', TRUE),
    ('dr.vikram.nair@cura.local',  'Greenfield Community Health Centre', 'SYN-GENM-0005', 'General Medicine', 19,  400.00,
        'Senior general practitioner with extensive community-health and diabetes-care experience.', FALSE)
) AS v(email, hospital_name, license, specialization, years, fee, bio, video)
JOIN users u     ON u.email = v.email
JOIN hospitals h ON h.name  = v.hospital_name;
