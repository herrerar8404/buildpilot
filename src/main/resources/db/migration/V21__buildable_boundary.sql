-- No default setbacks, geometry repairs, conversions or cost changes.
CREATE TABLE project_buildable_vertices (
    project_id BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    vertex_index INTEGER NOT NULL,
    vertex_x NUMERIC(10,2) NOT NULL CHECK(vertex_x>=0),
    vertex_y NUMERIC(10,2) NOT NULL CHECK(vertex_y>=0),
    PRIMARY KEY(project_id,vertex_index)
);
