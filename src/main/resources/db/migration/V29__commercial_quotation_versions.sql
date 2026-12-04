-- Previously cached amounts are preserved. Exact historical unit prices are not invented.
ALTER TABLE element_materials ADD COLUMN estimated_unit_price NUMERIC(12,2);
ALTER TABLE element_materials ADD COLUMN basis_area NUMERIC(14,4);
UPDATE element_materials SET estimated_unit_price=unit_price_override WHERE unit_price_override IS NOT NULL;
ALTER TABLE quotations ADD COLUMN basis_version_id BIGINT;
ALTER TABLE quotations ADD COLUMN basis_warnings JSONB NOT NULL DEFAULT '[]';
CREATE TABLE commercial_owner (
 singleton INTEGER PRIMARY KEY CHECK(singleton=1), owner_id VARCHAR(36) NOT NULL,
 display_name VARCHAR(120) NOT NULL, revision BIGINT NOT NULL CHECK(revision>0)
);
INSERT INTO commercial_owner VALUES(1,gen_random_uuid()::text,'',1);
CREATE TABLE quotation_versions (
 id BIGSERIAL PRIMARY KEY, project_id BIGINT NOT NULL REFERENCES projects(id),
 version_number BIGINT NOT NULL CHECK(version_number>0), snapshot JSONB NOT NULL,
 author_id VARCHAR(36) NOT NULL, author_name VARCHAR(120) NOT NULL,
 note VARCHAR(2000) NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 pdf BYTEA NOT NULL, pdf_sha256 VARCHAR(64) NOT NULL,
 UNIQUE(project_id,version_number)
);
ALTER TABLE quotations ADD CONSTRAINT quotation_basis_version FOREIGN KEY(basis_version_id) REFERENCES quotation_versions(id);
CREATE FUNCTION prevent_quotation_version_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Commercial quotation versions are immutable; create a new version'; END $$;
CREATE TRIGGER immutable_quotation_version BEFORE UPDATE OR DELETE ON quotation_versions
 FOR EACH ROW EXECUTE FUNCTION prevent_quotation_version_mutation();
