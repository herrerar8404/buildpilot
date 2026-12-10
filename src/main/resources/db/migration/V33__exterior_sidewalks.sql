ALTER TABLE construction_elements ADD COLUMN exterior_level_id BIGINT REFERENCES project_levels(id);
ALTER TABLE construction_elements ALTER COLUMN room_id DROP NOT NULL;
ALTER TABLE construction_elements ADD CONSTRAINT chk_element_location
    CHECK ((room_id IS NOT NULL) <> (exterior_level_id IS NOT NULL));
ALTER TABLE construction_elements DROP CONSTRAINT chk_elements_element_type;
ALTER TABLE construction_elements ADD CONSTRAINT chk_elements_element_type
    CHECK (element_type IN ('WALL','FLOOR','ROOF','SLAB','COLUMN','DOOR','WINDOW','STAIRS','CEILING',
                           'OTHER','DECORATIVE_TRIM','SIDEWALK_LAYER','CURB'));

CREATE INDEX idx_exterior_element_level ON construction_elements(exterior_level_id) WHERE exterior_level_id IS NOT NULL;

CREATE TABLE sidewalks (
    id BIGSERIAL PRIMARY KEY,
    level_id BIGINT NOT NULL REFERENCES project_levels(id),
    name VARCHAR(100) NOT NULL,
    definition JSONB NOT NULL,
    outline JSONB NOT NULL,
    revision BIGINT NOT NULL DEFAULT 1
);
CREATE INDEX idx_sidewalk_level ON sidewalks(level_id);

CREATE TABLE sidewalk_components (
    element_id BIGINT PRIMARY KEY REFERENCES construction_elements(id),
    sidewalk_id BIGINT NOT NULL REFERENCES sidewalks(id),
    position INTEGER NOT NULL,
    area NUMERIC(14,4),
    length NUMERIC(14,4),
    volume NUMERIC(14,4)
);
CREATE INDEX idx_sidewalk_components_parent ON sidewalk_components(sidewalk_id, position);
