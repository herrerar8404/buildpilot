CREATE TABLE staircases (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES projects(id),
    from_level_id BIGINT NOT NULL REFERENCES project_levels(id),
    to_level_id BIGINT REFERENCES project_levels(id),
    name VARCHAR(80) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 1,
    definition JSONB NOT NULL,
    geometry JSONB NOT NULL
);
CREATE INDEX idx_stair_project ON staircases(project_id);

CREATE TABLE stair_components (
    element_id BIGINT PRIMARY KEY REFERENCES construction_elements(id),
    stair_id BIGINT NOT NULL REFERENCES staircases(id),
    area NUMERIC(14,4),
    length NUMERIC(14,4),
    volume NUMERIC(14,4),
    pieces NUMERIC(14,4)
);
CREATE INDEX idx_stair_components_stair ON stair_components(stair_id);

CREATE TABLE stair_hole_links (
    stair_id BIGINT NOT NULL REFERENCES staircases(id) ON DELETE CASCADE,
    hole_id BIGINT NOT NULL REFERENCES surface_holes(id),
    PRIMARY KEY (stair_id,hole_id)
);

CREATE TABLE stair_landing_links (
    stair_id BIGINT NOT NULL REFERENCES staircases(id) ON DELETE CASCADE,
    surface_id BIGINT NOT NULL REFERENCES horizontal_surfaces(id),
    PRIMARY KEY (stair_id,surface_id)
);

ALTER TABLE construction_elements DROP CONSTRAINT chk_elements_element_type;
ALTER TABLE construction_elements ADD CONSTRAINT chk_elements_element_type CHECK (element_type IN
    ('WALL','FLOOR','ROOF','SLAB','COLUMN','DOOR','WINDOW','STAIRS','CEILING','OTHER',
     'DECORATIVE_TRIM','SIDEWALK_LAYER','CURB','STAIR_COMPONENT'));
