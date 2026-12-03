-- Add immutable structural drafts; never infer engineering properties for existing projects.
ALTER TABLE projects ADD COLUMN structural_epoch BIGINT NOT NULL DEFAULT 0 CHECK(structural_epoch>=0);
CREATE TABLE structural_revisions (
 id BIGSERIAL PRIMARY KEY,
 project_id BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
 revision_number BIGINT NOT NULL CHECK(revision_number>0),
 architecture_epoch BIGINT NOT NULL CHECK(architecture_epoch>=0),
 schema_version INTEGER NOT NULL CHECK(schema_version=1),
 owner_identity VARCHAR(120) NOT NULL,
 input_json TEXT NOT NULL,
 architecture_json TEXT NOT NULL,
 context_json TEXT NOT NULL,
 input_hash VARCHAR(64) NOT NULL,
 architecture_hash VARCHAR(64) NOT NULL,
 snapshot_hash VARCHAR(64) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 UNIQUE(project_id,revision_number)
);
CREATE FUNCTION prevent_structural_revision_update() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 RAISE EXCEPTION 'Structural revisions are immutable; create a new revision';
END $$;
CREATE TRIGGER immutable_structural_revision BEFORE UPDATE ON structural_revisions
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
