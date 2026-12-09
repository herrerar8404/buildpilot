CREATE TABLE app_accounts (
    username VARCHAR(80) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    owner BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX app_single_owner ON app_accounts (owner) WHERE owner;

CREATE TABLE project_memberships (
    project_id BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    username VARCHAR(80) NOT NULL REFERENCES app_accounts(username),
    role VARCHAR(16) NOT NULL CHECK (role IN ('EDITOR', 'CONSULTA')),
    PRIMARY KEY (project_id, username)
);

CREATE TABLE collaboration_audit (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT,
    actor VARCHAR(80) NOT NULL,
    action VARCHAR(100) NOT NULL,
    resource VARCHAR(255) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX collaboration_audit_project ON collaboration_audit (project_id, id DESC);

ALTER TABLE projects ADD COLUMN edit_revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE rooms ADD COLUMN edit_revision BIGINT NOT NULL DEFAULT 0;
