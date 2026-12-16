ALTER TABLE quotation_structural_estimates
    ADD COLUMN excluded_lines integer[] NOT NULL DEFAULT '{}';
