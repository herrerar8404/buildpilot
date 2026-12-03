-- Existing rectangles, manual elements and LEGACY shapes keep their geometry and costs.
ALTER TABLE rooms ADD COLUMN enclosure VARCHAR(20) NOT NULL DEFAULT 'UNSPECIFIED';
ALTER TABLE rooms ADD CONSTRAINT chk_room_enclosure CHECK(enclosure IN ('UNSPECIFIED','OPEN','CLOSED'));
CREATE TABLE room_vertices (
    room_id BIGINT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
    vertex_index INTEGER NOT NULL,
    vertex_x NUMERIC(10,2) NOT NULL CHECK(vertex_x>=0),
    vertex_y NUMERIC(10,2) NOT NULL CHECK(vertex_y>=0),
    PRIMARY KEY(room_id,vertex_index)
);
CREATE TABLE surface_vertices (
    surface_id BIGINT NOT NULL REFERENCES horizontal_surfaces(id) ON DELETE CASCADE,
    vertex_index INTEGER NOT NULL,
    vertex_x NUMERIC(10,2) NOT NULL CHECK(vertex_x>=0),
    vertex_y NUMERIC(10,2) NOT NULL CHECK(vertex_y>=0),
    PRIMARY KEY(surface_id,vertex_index)
);
CREATE TABLE surface_attachment_vertices (
    attachment_id BIGINT NOT NULL REFERENCES surface_attachments(id) ON DELETE CASCADE,
    vertex_index INTEGER NOT NULL,
    vertex_x NUMERIC(10,2) NOT NULL CHECK(vertex_x>=0),
    vertex_y NUMERIC(10,2) NOT NULL CHECK(vertex_y>=0),
    PRIMARY KEY(attachment_id,vertex_index)
);
ALTER TABLE rooms DROP CONSTRAINT chk_rooms_wall_count_by_shape;
ALTER TABLE rooms ADD CONSTRAINT chk_rooms_wall_count_by_shape CHECK (
    (geometry_mode='PHYSICAL_WALLS' AND shape_type IN ('RECTANGLE','IRREGULAR') AND wall_count>=0)
    OR (geometry_mode='LEGACY' AND ((shape_type='OPEN_AREA' AND wall_count>=2) OR (shape_type IN ('RECTANGLE','IRREGULAR') AND wall_count>=3)))
);
ALTER TABLE physical_walls DROP CONSTRAINT physical_walls_side_number_check;
ALTER TABLE physical_walls ADD CONSTRAINT physical_walls_side_number_check CHECK(side_number BETWEEN 1 AND 100);
ALTER TABLE physical_walls DROP CONSTRAINT chk_shared_wall_membership;
ALTER TABLE physical_walls ADD CONSTRAINT chk_shared_wall_membership CHECK (
    (shared_room_id IS NULL AND shared_side_number IS NULL AND shared_offset IS NULL)
    OR (shared_room_id IS NOT NULL AND shared_room_id<>room_id AND shared_side_number BETWEEN 1 AND 100
        AND shared_side_number IS NOT NULL AND shared_offset IS NOT NULL AND shared_offset>=0)
);
ALTER TABLE physical_walls ALTER COLUMN length TYPE NUMERIC(12,4);
ALTER TABLE physical_walls ALTER COLUMN side_offset TYPE NUMERIC(12,4);
ALTER TABLE physical_walls ALTER COLUMN shared_offset TYPE NUMERIC(12,4);
ALTER TABLE wall_openings ALTER COLUMN position_x TYPE NUMERIC(12,4);
