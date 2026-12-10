package com.acdiorr.buildpilot.trim;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Component
public class TrimSupportGuard {
    private final JdbcTemplate db;

    public TrimSupportGuard(JdbcTemplate db) { this.db = db; }

    public void wall(long id) {
        check("SELECT EXISTS (SELECT 1 FROM decorative_trim_segments WHERE wall_id=?)", id);
    }

    public void surface(long id) {
        check("SELECT EXISTS (SELECT 1 FROM decorative_trim_segments WHERE surface_id=?)", id);
    }

    public void room(long id) {
        check("""
            SELECT EXISTS (SELECT 1 FROM decorative_trims t JOIN construction_elements e ON e.id=t.element_id WHERE e.room_id=?
              UNION ALL SELECT 1 FROM decorative_trim_segments t JOIN physical_walls w ON w.id=t.wall_id
                WHERE w.room_id=? OR w.shared_room_id=?
              UNION ALL SELECT 1 FROM decorative_trim_segments t JOIN surface_attachments a ON a.surface_id=t.surface_id
                WHERE a.room_id=?)
            """, id, id, id, id);
    }

    private void check(String sql, Object... ids) {
        if (Boolean.TRUE.equals(db.queryForObject(sql, Boolean.class, ids))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Hay cornisas o molduras vinculadas. Reasigna o retira esos tramos antes de cambiar su soporte.");
        }
    }
}
