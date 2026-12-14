CREATE TABLE preliminary_layout_selections (
    id BIGSERIAL PRIMARY KEY,
    structural_revision_id BIGINT NOT NULL REFERENCES structural_revisions(id) ON DELETE CASCADE,
    selection_hash VARCHAR(64) NOT NULL,
    snapshot_json TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (structural_revision_id, selection_hash)
);

CREATE TRIGGER immutable_preliminary_layout_selection BEFORE UPDATE ON preliminary_layout_selections
    FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
