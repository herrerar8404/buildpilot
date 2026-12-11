CREATE TABLE frame_dossiers (
    id BIGSERIAL PRIMARY KEY,
    structural_revision_id BIGINT NOT NULL REFERENCES structural_revisions(id) ON DELETE CASCADE,
    load_package_id BIGINT REFERENCES structural_load_packages(id),
    revision_number BIGINT NOT NULL CHECK (revision_number > 0),
    input_json TEXT NOT NULL,
    snapshot_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (structural_revision_id, revision_number)
);

CREATE TRIGGER immutable_frame_dossier BEFORE UPDATE ON frame_dossiers
    FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
