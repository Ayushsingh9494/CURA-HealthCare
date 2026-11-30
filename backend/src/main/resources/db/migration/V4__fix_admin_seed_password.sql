-- ============================================================
-- V4: Fix seeded admin password hash
-- The hash seeded in V1 did not match the documented dev password
-- "Admin@1234", so the seeded admin could never sign in.
-- V1 is left untouched (Flyway checksums); this corrects the row.
-- Password: Admin@1234  (local development only — change before any real deployment)
-- ============================================================

UPDATE users
SET password_hash = '$2a$12$NEYFIq8T7gPABvhT.mlve.Ka6UDYyf9J7Xkup7UCBMm6XmHnTbAuC',
    updated_at    = NOW()
WHERE email = 'admin@cura.local'
  AND password_hash = '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQJqhN8/LetDbHUfp2ZJqYlFO';
