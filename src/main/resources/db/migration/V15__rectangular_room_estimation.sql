-- Do not reinterpret or backfill historical geometry. Only new estimator-owned slots get keys.
ALTER TABLE construction_elements ADD COLUMN generation_key VARCHAR(20);
ALTER TABLE construction_elements ADD CONSTRAINT uq_room_generation_key UNIQUE (room_id, generation_key);
ALTER TABLE construction_elements ADD CONSTRAINT chk_generation_key
    CHECK (generation_key IS NULL OR generation_key IN ('WALL_1', 'WALL_2', 'WALL_3', 'WALL_4', 'FLOOR', 'CEILING'));
CREATE TABLE room_openings (
    room_id BIGINT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
    opening_index INTEGER NOT NULL,
    wall_number INTEGER NOT NULL CHECK (wall_number BETWEEN 1 AND 4),
    opening_type VARCHAR(10) NOT NULL CHECK (opening_type IN ('DOOR', 'WINDOW')),
    width NUMERIC(10,2) NOT NULL CHECK (width > 0),
    height NUMERIC(10,2) NOT NULL CHECK (height > 0),
    PRIMARY KEY (room_id, opening_index)
);
