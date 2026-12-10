package com.acdiorr.buildpilot.sidewalk;

import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.service.PlanGeometry;
import java.util.List;
import org.locationtech.jts.geom.Polygon;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class SidewalkFootprints {
    public record Footprint(long id, long level, String name, Polygon polygon, boolean exterior) {}
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public SidewalkFootprints(JdbcTemplate db, ObjectMapper json) { this.db = db; this.json = json; }

    public List<Footprint> list(long project) {
        return db.query("""
            SELECT s.id,s.name,s.level_id,s.outline::text,s.definition->>'scope' FROM sidewalks s
            JOIN project_levels l ON l.id=s.level_id WHERE l.project_id=? ORDER BY s.id
            """, (rs, row) -> new Footprint(rs.getLong(1), rs.getLong(3), rs.getString(2),
                SidewalkGeometry.polygon(List.of(json.readValue(rs.getString(4), SidewalkGeometry.Point[].class))), "EXTERIOR".equals(rs.getString(5))), project);
    }

    public static boolean overlaps(Polygon a, Polygon b) { return a.relate(b, "T********"); }

    public static boolean overlapsSurface(Footprint sidewalk, HorizontalSurface surface) {
        return surface.getKind() != HorizontalSurface.Kind.ROOF
            && surface.getAttachments().stream().anyMatch(a -> a.getRoom().getLevel().getId().equals(sidewalk.level()))
            && overlaps(sidewalk.polygon(), PlanGeometry.shape(surface.getBounds(), surface.getContour()));
    }
}
