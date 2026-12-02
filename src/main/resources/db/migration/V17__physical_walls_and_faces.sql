-- Preserve all historical geometry/estimates; new spaces explicitly use the physical model.
ALTER TABLE rooms ADD COLUMN geometry_mode VARCHAR(20) NOT NULL DEFAULT 'LEGACY';
ALTER TABLE rooms ADD CONSTRAINT chk_geometry_mode CHECK (geometry_mode IN ('LEGACY','PHYSICAL_WALLS'));
ALTER TABLE rooms DROP CONSTRAINT IF EXISTS chk_rooms_wall_count_by_shape;
ALTER TABLE rooms ADD CONSTRAINT chk_rooms_wall_count_by_shape CHECK (
    (geometry_mode='PHYSICAL_WALLS' AND shape_type='RECTANGLE' AND wall_count>=0)
    OR (geometry_mode='LEGACY' AND ((shape_type='OPEN_AREA' AND wall_count>=2)
        OR (shape_type IN ('RECTANGLE','IRREGULAR') AND wall_count>=3)))
);
CREATE TABLE physical_walls (
    id BIGSERIAL PRIMARY KEY,
    room_id BIGINT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL CHECK (length(trim(name))>0),
    side_number INTEGER NOT NULL CHECK (side_number BETWEEN 1 AND 4),
    side_offset NUMERIC(10,2) NOT NULL CHECK (side_offset>=0),
    length NUMERIC(10,2) NOT NULL CHECK (length>0),
    height NUMERIC(10,2) NOT NULL CHECK (height>0),
    thickness NUMERIC(10,2) NOT NULL CHECK (thickness>0),
    structural_role VARCHAR(30) NOT NULL CHECK (structural_role IN ('UNDETERMINED','PARTITION','LOAD_BEARING_PROPOSED'))
);
CREATE INDEX idx_physical_walls_room ON physical_walls(room_id);
CREATE TABLE wall_openings (
    id BIGSERIAL PRIMARY KEY,
    wall_id BIGINT NOT NULL REFERENCES physical_walls(id) ON DELETE CASCADE,
    opening_type VARCHAR(10) NOT NULL CHECK (opening_type IN ('DOOR','WINDOW')),
    position_x NUMERIC(10,2) NOT NULL CHECK (position_x>=0),
    position_y NUMERIC(10,2) NOT NULL CHECK (position_y>=0),
    width NUMERIC(10,2) NOT NULL CHECK (width>0),
    height NUMERIC(10,2) NOT NULL CHECK (height>0)
);
CREATE INDEX idx_wall_openings_wall ON wall_openings(wall_id);
ALTER TABLE construction_elements ADD COLUMN physical_wall_id BIGINT REFERENCES physical_walls(id) ON DELETE CASCADE;
ALTER TABLE construction_elements ADD COLUMN wall_component VARCHAR(10);
ALTER TABLE construction_elements ADD CONSTRAINT chk_wall_component CHECK (
    (physical_wall_id IS NULL AND wall_component IS NULL)
    OR (physical_wall_id IS NOT NULL AND wall_component IS NOT NULL
        AND wall_component IN ('BODY','FACE_A','FACE_B') AND generation_key IS NULL
        AND element_type='WALL' AND unit_measure='M2')
);
ALTER TABLE construction_elements ADD CONSTRAINT uq_wall_component UNIQUE (physical_wall_id,wall_component);
