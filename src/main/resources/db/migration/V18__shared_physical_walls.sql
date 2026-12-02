-- Existing walls remain unshared; their components and material lines are unchanged.
ALTER TABLE physical_walls ADD COLUMN shared_room_id BIGINT REFERENCES rooms(id);
ALTER TABLE physical_walls ADD COLUMN shared_side_number INTEGER;
ALTER TABLE physical_walls ADD COLUMN shared_offset NUMERIC(10,2);
ALTER TABLE physical_walls ADD CONSTRAINT chk_shared_wall_membership CHECK (
    (shared_room_id IS NULL AND shared_side_number IS NULL AND shared_offset IS NULL)
    OR (shared_room_id IS NOT NULL AND shared_room_id <> room_id
        AND shared_side_number IS NOT NULL AND shared_side_number BETWEEN 1 AND 4
        AND shared_offset IS NOT NULL AND shared_offset >= 0)
);
CREATE INDEX idx_physical_walls_shared_room ON physical_walls(shared_room_id);
