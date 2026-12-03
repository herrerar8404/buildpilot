-- No existing floor/ceiling/manual estimate is converted or regenerated.
CREATE TABLE horizontal_surfaces (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    owner_room_id BIGINT NOT NULL REFERENCES rooms(id),
    name VARCHAR(100) NOT NULL CHECK (length(trim(name))>0),
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('FLOOR','ROOF','INTERFLOOR')),
    position_x NUMERIC(10,2) NOT NULL CHECK(position_x>=0),
    position_y NUMERIC(10,2) NOT NULL CHECK(position_y>=0),
    width NUMERIC(10,2) NOT NULL CHECK(width>0),
    length NUMERIC(10,2) NOT NULL CHECK(length>0),
    elevation NUMERIC(10,2) NOT NULL,
    thickness NUMERIC(10,2) NOT NULL CHECK(thickness>0)
);
CREATE INDEX idx_horizontal_surfaces_project ON horizontal_surfaces(project_id);
CREATE INDEX idx_horizontal_surfaces_owner ON horizontal_surfaces(owner_room_id);
CREATE TABLE surface_holes (
    id BIGSERIAL PRIMARY KEY,
    surface_id BIGINT NOT NULL REFERENCES horizontal_surfaces(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL CHECK(length(trim(name))>0),
    position_x NUMERIC(10,2) NOT NULL CHECK(position_x>=0),
    position_y NUMERIC(10,2) NOT NULL CHECK(position_y>=0),
    width NUMERIC(10,2) NOT NULL CHECK(width>0),
    length NUMERIC(10,2) NOT NULL CHECK(length>0)
);
CREATE INDEX idx_surface_holes_parent ON surface_holes(surface_id);
CREATE TABLE surface_attachments (
    id BIGSERIAL PRIMARY KEY,
    surface_id BIGINT NOT NULL REFERENCES horizontal_surfaces(id) ON DELETE CASCADE,
    room_id BIGINT NOT NULL REFERENCES rooms(id),
    face VARCHAR(10) NOT NULL CHECK(face IN ('TOP','BOTTOM')),
    position_x NUMERIC(10,2) NOT NULL CHECK(position_x>=0),
    position_y NUMERIC(10,2) NOT NULL CHECK(position_y>=0),
    width NUMERIC(10,2) NOT NULL CHECK(width>0),
    length NUMERIC(10,2) NOT NULL CHECK(length>0),
    UNIQUE(id,surface_id)
);
CREATE INDEX idx_surface_attachments_room ON surface_attachments(room_id);
CREATE INDEX idx_surface_attachments_parent ON surface_attachments(surface_id);
ALTER TABLE construction_elements ADD COLUMN horizontal_surface_id BIGINT REFERENCES horizontal_surfaces(id) ON DELETE CASCADE;
ALTER TABLE construction_elements ADD COLUMN surface_attachment_id BIGINT UNIQUE;
ALTER TABLE construction_elements ADD COLUMN surface_component VARCHAR(10);
ALTER TABLE construction_elements ADD CONSTRAINT fk_surface_component_attachment
    FOREIGN KEY(surface_attachment_id,horizontal_surface_id) REFERENCES surface_attachments(id,surface_id) ON DELETE CASCADE;
ALTER TABLE construction_elements ADD CONSTRAINT chk_horizontal_component CHECK (
    (horizontal_surface_id IS NULL AND surface_attachment_id IS NULL AND surface_component IS NULL)
    OR (horizontal_surface_id IS NOT NULL AND surface_component IS NOT NULL
        AND physical_wall_id IS NULL AND generation_key IS NULL AND unit_measure='M2'
        AND ((surface_component='BODY' AND surface_attachment_id IS NULL)
          OR (surface_component IN ('TOP','BOTTOM') AND surface_attachment_id IS NOT NULL)))
);
CREATE UNIQUE INDEX uq_surface_body ON construction_elements(horizontal_surface_id) WHERE surface_component='BODY';
