ALTER TABLE quotation_structural_estimates
    ADD COLUMN excluded_beam_allocations integer[] NOT NULL DEFAULT '{}';
