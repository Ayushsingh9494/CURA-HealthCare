-- ============================================================
-- V6 — Audit log
-- Milestone 4. Records WHO did WHAT to WHICH resource and whether it was allowed.
-- Never stores record contents (no PHI) — only identifiers and request metadata.
-- ============================================================

CREATE TABLE audit_logs (
    id               BIGSERIAL     PRIMARY KEY,
    user_id          BIGINT        REFERENCES users(id),
    action           VARCHAR(100)  NOT NULL,
    resource_type    VARCHAR(100),
    resource_id      BIGINT,
    outcome          VARCHAR(20)   NOT NULL CHECK (outcome IN ('SUCCESS', 'DENIED')),
    ip_address       VARCHAR(45),
    user_agent       VARCHAR(500),
    request_method   VARCHAR(10),
    request_path     VARCHAR(500),
    timestamp        TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE audit_logs IS 'Append-only access log for clinical data; identifiers only, no PHI';

CREATE INDEX idx_audit_user_id   ON audit_logs(user_id);
CREATE INDEX idx_audit_timestamp ON audit_logs(timestamp);
CREATE INDEX idx_audit_action    ON audit_logs(action);
CREATE INDEX idx_audit_resource  ON audit_logs(resource_type, resource_id);
