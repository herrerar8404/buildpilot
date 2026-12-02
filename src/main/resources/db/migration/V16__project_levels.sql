-- Each existing project gets a reference ground level. Unknown heights stay unknown.
CREATE TABLE project_levels (
    id BIGSERIAL PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    level_index INTEGER NOT NULL CHECK (level_index BETWEEN 0 AND 1),
    name VARCHAR(100) NOT NULL CHECK (length(trim(name)) > 0),
    elevation NUMERIC(10,2),
    height NUMERIC(10,2) CHECK (height IS NULL OR height > 0),
    reference_elevation BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_project_level_index UNIQUE (project_id, level_index),
    CONSTRAINT uq_project_level_identity UNIQUE (project_id, id),
    CONSTRAINT chk_reference_elevation CHECK (NOT reference_elevation OR (elevation IS NOT NULL AND elevation = 0))
);
INSERT INTO project_levels (project_id, level_index, name, elevation, reference_elevation)
SELECT id, 0, 'Planta baja', 0, TRUE FROM projects;
ALTER TABLE rooms ADD COLUMN level_id BIGINT;
UPDATE rooms r SET level_id = l.id FROM project_levels l WHERE l.project_id = r.project_id AND l.level_index = 0;
ALTER TABLE rooms ALTER COLUMN level_id SET NOT NULL;
ALTER TABLE rooms ADD CONSTRAINT fk_room_project_level
    FOREIGN KEY (project_id, level_id) REFERENCES project_levels(project_id, id);
CREATE INDEX idx_rooms_level_id ON rooms(level_id);
