package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.FloorPlanResponseDto;
import com.acdiorr.buildpilot.dto.FloorPlanRoomDto;
import com.acdiorr.buildpilot.dto.PhysicalWallGeometryDto;
import com.acdiorr.buildpilot.dto.ProjectLevelResponseDto;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import com.acdiorr.buildpilot.entity.PlanVertex;
import com.acdiorr.buildpilot.entity.SurfaceRect;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Polygon;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PreliminaryLayoutService {
    private static final String NOTICE = "Estimación preliminar para presupuesto. Requiere revisión estructural antes de construir.";
    private static final String RULE = "wall-alignment-v1";
    private static final GeometryFactory GEOMETRY = new GeometryFactory();
    private static final Comparator<Point> POINT_ORDER = Comparator.comparing(Point::x).thenComparing(Point::y);
    private static final Comparator<Axis> AXIS_ORDER = Comparator.comparing(Axis::start, POINT_ORDER).thenComparing(Axis::end, POINT_ORDER);

    private final StructuralRevisionService revisions;
    private final ObjectMapper json;

    public enum Direction { X, Y }
    public record Point(BigDecimal x, BigDecimal y) {
        public Point {
            x = x.stripTrailingZeros();
            y = y.stripTrailingZeros();
        }
    }
    public record Axis(Point start, Point end) {
        boolean orthogonal() { return start.x().equals(end.x()) || start.y().equals(end.y()); }
        Direction direction() { return start.y().equals(end.y()) ? Direction.X : Direction.Y; }
        LineString line() { return GEOMETRY.createLineString(new Coordinate[]{coordinate(start), coordinate(end)}); }
    }
    public record WallReference(Long levelId, Long wallId) {}
    public record Beam(Axis axis, List<WallReference> sourceWalls) {}
    public record Alternative(Direction direction, List<Point> columnAxes, List<Beam> beamAxes) {}
    public record Space(Long id, Long levelId, String roomType, boolean locatable) {}
    public record Preview(Long structuralRevisionId, Long revisionNumber, String snapshotHash, boolean stale,
            String rule, String notice, List<Long> keptClearRoomIds, List<Space> spaces, List<Alternative> alternatives,
            List<String> findings, List<String> pending) {}
    private record Wall(PhysicalWallGeometryDto source, Axis axis) {}

    @Transactional(readOnly = true)
    public Preview preview(Long projectId, Long revisionId, List<Long> roomIds) {
        if (roomIds.size() > 30) throw new StructuralConflictException("Selecciona hasta 30 espacios para mantener libres.");
        var keptClear = roomIds.stream().distinct().sorted().toList();
        var revision = revisions.get(projectId, revisionId);
        var plan = json.convertValue(revision.architecture(), FloorPlanResponseDto.class);
        var rooms = orEmpty(plan.getRooms());
        var clearance = new HashMap<Long, List<Polygon>>();
        for (Long id : keptClear) {
            var room = rooms.stream().filter(item -> id.equals(item.getId())).findFirst()
                    .orElseThrow(() -> new StructuralConflictException("El espacio #" + id + " no pertenece a la captura."));
            if (!locatable(room)) throw new StructuralConflictException("El espacio #" + id + " necesita un contorno ubicado.");
            clearance.computeIfAbsent(room.getLevelId(), level -> new ArrayList<>()).add(footprint(room));
        }
        var levels = orEmpty(plan.getLevels()).stream().sorted(Comparator.comparingInt(ProjectLevelResponseDto::levelIndex)).toList();
        var findings = new ArrayList<String>();
        List<Alternative> alternatives = List.of();
        if (revision.input().system() == SystemType.CM1) {
            findings.add("La búsqueda actual propone ejes de marcos de concreto para capturas RC1 o MX1.");
        } else if (levels.size() != revision.input().declaredLevels() || levels.isEmpty() || levels.size() > 2) {
            findings.add("Ajusta la captura para que las plantas declaradas coincidan con el plano.");
        } else {
            alternatives = alternatives(levels, rooms, clearance);
            if (alternatives.isEmpty()) {
                findings.add("La búsqueda no encontró tramos rectos de muro sin aberturas, libres de los espacios protegidos y coincidentes en todas las plantas.");
            }
        }
        if (revision.input().system() == SystemType.MX1) {
            findings.add("Esta búsqueda cubre los ejes de los marcos. La interacción con la mampostería sigue pendiente.");
        }
        if (revision.stale()) findings.add("La vista corresponde a una captura histórica. Genera otra captura para comparar el plano vigente.");

        var spaces = rooms.stream().map(room -> new Space(room.getId(), room.getLevelId(),
                room.getRoomType() == null ? "OTHER" : room.getRoomType().name(), locatable(room))).toList();
        return new Preview(revision.id(), revision.revisionNumber(), revision.snapshotHash(), revision.stale(), RULE, NOTICE,
                keptClear, spaces, alternatives, List.copyOf(findings),
                List.of("Pendientes las cotas de los elementos, su sección y sus conexiones.",
                        "Pendientes la revisión de interferencias tridimensionales, resistencia, estabilidad y cumplimiento."));
    }

    private List<Alternative> alternatives(List<ProjectLevelResponseDto> levels, List<FloorPlanRoomDto> rooms,
            Map<Long, List<Polygon>> clearance) {
        Map<Axis, List<WallReference>> matches = new TreeMap<>(AXIS_ORDER);
        for (var level : levels) {
            var walls = new TreeMap<Long, Wall>();
            for (var room : rooms) {
                if (!level.id().equals(room.getLevelId())) continue;
                for (var wall : orEmpty(room.getWalls())) {
                    var axis = axis(wall);
                    if (axis != null) walls.putIfAbsent(wall.id(), new Wall(wall, axis));
                }
            }
            var openingProjections = walls.values().stream()
                    .flatMap(wall -> orEmpty(wall.source().openings()).stream()
                            .map(opening -> openingProjection(wall.source(), opening)))
                    .toList();
            Map<Axis, Long> eligible = new TreeMap<>(AXIS_ORDER);
            for (var wall : walls.values()) {
                if (!orEmpty(wall.source().openings()).isEmpty() || !wall.axis().orthogonal()) continue;
                var line = wall.axis().line();
                if (clearance.getOrDefault(level.id(), List.of()).stream().anyMatch(line::intersects)
                        || openingProjections.stream().anyMatch(line::intersects)) continue;
                eligible.putIfAbsent(wall.axis(), wall.source().id());
            }
            eligible.forEach((axis, wallId) -> matches.computeIfAbsent(axis, ignored -> new ArrayList<>())
                    .add(new WallReference(level.id(), wallId)));
        }
        var result = new ArrayList<Alternative>();
        for (var direction : Direction.values()) {
            var beams = matches.entrySet().stream()
                    .filter(entry -> entry.getKey().direction() == direction && entry.getValue().size() == levels.size())
                    .map(entry -> new Beam(entry.getKey(), List.copyOf(entry.getValue()))).toList();
            if (beams.isEmpty()) continue;
            var points = new TreeSet<>(POINT_ORDER);
            for (var beam : beams) {
                points.add(beam.axis().start());
                points.add(beam.axis().end());
            }
            result.add(new Alternative(direction, List.copyOf(points), beams));
        }
        return List.copyOf(result);
    }

    private static Axis axis(PhysicalWallGeometryDto wall) {
        if (wall.startX() == null || wall.startY() == null || wall.endX() == null || wall.endY() == null) return null;
        var start = new Point(wall.startX(), wall.startY());
        var end = new Point(wall.endX(), wall.endY());
        int order = POINT_ORDER.compare(start, end);
        if (order == 0) return null;
        return order < 0 ? new Axis(start, end) : new Axis(end, start);
    }

    private static LineString openingProjection(PhysicalWallGeometryDto wall, PhysicalWallGeometryDto.Opening opening) {
        double length = wall.length().doubleValue();
        var start = new Coordinate(wall.startX().doubleValue(), wall.startY().doubleValue());
        double dx = wall.endX().doubleValue() - start.x;
        double dy = wall.endY().doubleValue() - start.y;
        double from = opening.x().doubleValue() / length;
        double to = opening.x().add(opening.width()).doubleValue() / length;
        return GEOMETRY.createLineString(new Coordinate[]{
                new Coordinate(start.x + from * dx, start.y + from * dy),
                new Coordinate(start.x + to * dx, start.y + to * dy)
        });
    }

    private static boolean locatable(FloorPlanRoomDto room) {
        return room.getLevelId() != null && room.getArea() != null && room.getArea().signum() > 0
                && room.getPositionX() != null && room.getPositionY() != null;
    }

    private static Polygon footprint(FloorPlanRoomDto room) {
        var bounds = new SurfaceRect(room.getPositionX(), room.getPositionY(), room.getWidth(), room.getLength());
        var global = orEmpty(room.getContour()).stream()
                .map(vertex -> new PlanVertex(vertex.getX().add(room.getPositionX()),
                        vertex.getY().add(room.getPositionY()))).toList();
        return PlanGeometry.shape(bounds, global);
    }

    private static Coordinate coordinate(Point point) {
        return new Coordinate(point.x().doubleValue(), point.y().doubleValue());
    }

    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
