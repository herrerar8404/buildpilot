CREATE TABLE masonry_dossiers (
 id BIGSERIAL PRIMARY KEY,
 structural_revision_id BIGINT NOT NULL REFERENCES structural_revisions(id) ON DELETE CASCADE,
 load_package_id BIGINT REFERENCES structural_load_packages(id),
 revision_number BIGINT NOT NULL CHECK(revision_number > 0),
 owner_identity VARCHAR(120) NOT NULL,
 input_json TEXT NOT NULL,
 report_json TEXT NOT NULL,
 snapshot_hash VARCHAR(64) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 UNIQUE(structural_revision_id,revision_number)
);
CREATE TRIGGER immutable_masonry_dossier BEFORE UPDATE ON masonry_dossiers
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
