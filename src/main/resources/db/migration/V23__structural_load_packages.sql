CREATE TABLE structural_load_packages (
 id BIGSERIAL PRIMARY KEY,
 structural_revision_id BIGINT NOT NULL REFERENCES structural_revisions(id) ON DELETE CASCADE,
 revision_number BIGINT NOT NULL CHECK(revision_number > 0),
 owner_identity VARCHAR(120) NOT NULL,
 input_json TEXT NOT NULL,
 summary_json TEXT NOT NULL,
 snapshot_hash VARCHAR(64) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 UNIQUE(structural_revision_id,revision_number)
);
CREATE TRIGGER immutable_structural_load_package BEFORE UPDATE ON structural_load_packages
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
