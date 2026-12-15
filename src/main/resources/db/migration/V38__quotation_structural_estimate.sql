CREATE TABLE quotation_structural_estimates (
    quotation_id BIGINT PRIMARY KEY REFERENCES quotations(id) ON DELETE CASCADE,
    estimate_id BIGINT NOT NULL REFERENCES preliminary_structural_estimates(id) ON DELETE CASCADE,
    reviewed_basis VARCHAR(64)
);
