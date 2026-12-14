CREATE TABLE preliminary_structural_estimates (
    id BIGSERIAL PRIMARY KEY,
    selection_id BIGINT NOT NULL REFERENCES preliminary_layout_selections(id) ON DELETE CASCADE,
    snapshot_hash VARCHAR(64) NOT NULL,
    snapshot_json TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (selection_id, snapshot_hash)
);

CREATE TRIGGER immutable_preliminary_structural_estimate BEFORE UPDATE ON preliminary_structural_estimates
    FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
