CREATE TABLE recipe_catalog_lock (id INTEGER PRIMARY KEY CHECK (id=1));
INSERT INTO recipe_catalog_lock VALUES (1);
CREATE TABLE recipe_resource_catalog (
 id BIGSERIAL PRIMARY KEY, kind VARCHAR(20) NOT NULL CHECK (kind IN ('LABOR','EQUIPMENT')),
 name VARCHAR(150) NOT NULL, unit VARCHAR(30) NOT NULL, price NUMERIC(12,2) NOT NULL CHECK(price>=0),
 active BOOLEAN NOT NULL, revision BIGINT NOT NULL CHECK(revision>0)
);
CREATE TABLE work_recipes (id BIGSERIAL PRIMARY KEY, active BOOLEAN NOT NULL DEFAULT TRUE, revision BIGINT NOT NULL);
CREATE TABLE work_recipe_versions (
 id BIGSERIAL PRIMARY KEY, recipe_id BIGINT NOT NULL REFERENCES work_recipes(id),
 version_number BIGINT NOT NULL, definition JSONB NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(recipe_id,version_number)
);
CREATE TABLE work_recipe_applications (
 element_id BIGINT PRIMARY KEY REFERENCES construction_elements(id) ON DELETE CASCADE,
 recipe_id BIGINT NOT NULL REFERENCES work_recipes(id),
 version_id BIGINT NOT NULL REFERENCES work_recipe_versions(id), revision BIGINT NOT NULL,
 snapshot JSONB NOT NULL, updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX recipe_apps_recipe ON work_recipe_applications(recipe_id);
