ALTER TABLE construction_elements DROP CONSTRAINT chk_elements_element_type;
ALTER TABLE construction_elements ADD CONSTRAINT chk_elements_element_type
    CHECK (element_type IN ('WALL','FLOOR','ROOF','SLAB','COLUMN','DOOR','WINDOW','STAIRS','CEILING','OTHER','DECORATIVE_TRIM'));
ALTER TABLE construction_elements DROP CONSTRAINT chk_elements_unit_measure;
ALTER TABLE construction_elements ADD CONSTRAINT chk_elements_unit_measure
    CHECK (unit_measure IN ('PIECE','BAG','KG','TON','M','M2','M3','LITER','UNIT'));
ALTER TABLE construction_elements ALTER COLUMN generation_key TYPE VARCHAR(25);
ALTER TABLE construction_elements DROP CONSTRAINT chk_generation_key;
ALTER TABLE construction_elements ADD CONSTRAINT chk_generation_key
    CHECK (generation_key IN ('WALL_1','WALL_2','WALL_3','WALL_4','FLOOR','CEILING') OR generation_key LIKE 'TRIM:%');

CREATE TABLE decorative_trims (
    element_id BIGINT PRIMARY KEY REFERENCES construction_elements(id),
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('CORNICE','MOULDING')),
    profile VARCHAR(100),
    mounting_height NUMERIC(10,4) CHECK (mounting_height >= 0),
    section_height NUMERIC(10,4) CHECK (section_height > 0),
    projection NUMERIC(10,4) CHECK (projection > 0),
    section_area NUMERIC(12,6) CHECK (section_area > 0),
    unit_length NUMERIC(10,4) CHECK (unit_length > 0),
    revision BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE decorative_trim_segments (
    element_id BIGINT NOT NULL REFERENCES decorative_trims(element_id) ON DELETE CASCADE,
    ordinal INTEGER NOT NULL,
    wall_id BIGINT REFERENCES physical_walls(id),
    surface_id BIGINT REFERENCES horizontal_surfaces(id),
    edge_number INTEGER,
    face VARCHAR(8) NOT NULL,
    start_offset NUMERIC(12,4) NOT NULL CHECK (start_offset >= 0),
    length NUMERIC(12,4) NOT NULL CHECK (length > 0),
    PRIMARY KEY (element_id, ordinal),
    CHECK ((wall_id IS NOT NULL AND surface_id IS NULL AND edge_number IS NULL AND face IN ('FACE_A','FACE_B'))
        OR (wall_id IS NULL AND surface_id IS NOT NULL AND edge_number > 0 AND face = 'EDGE'))
);
CREATE INDEX trim_wall_support ON decorative_trim_segments(wall_id);
CREATE INDEX trim_roof_support ON decorative_trim_segments(surface_id);
