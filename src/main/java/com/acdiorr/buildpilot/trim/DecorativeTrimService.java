package com.acdiorr.buildpilot.trim;

import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.repository.*;
import com.acdiorr.buildpilot.recipe.RecipeService;
import com.acdiorr.buildpilot.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional
public class DecorativeTrimService {
    public enum Kind { CORNICE, MOULDING }
    public enum Face { FACE_A, FACE_B, EDGE }

    public record Segment(@Positive Long wallId, @Positive Long surfaceId, @Positive Integer edgeNumber,
        @NotNull Face face, @NotNull @DecimalMin("0") @Digits(integer=8,fraction=4) BigDecimal offset,
        @NotNull @Positive @Digits(integer=8,fraction=4) BigDecimal length) {}

    public record Input(@NotBlank @Size(max=120) String name, @NotNull Kind kind, @NotNull @Positive Long roomId,
        @Size(max=100) String profile, @DecimalMin("0") @Digits(integer=6,fraction=4) BigDecimal mountingHeight,
        @Positive @Digits(integer=6,fraction=4) BigDecimal sectionHeight,
        @Positive @Digits(integer=6,fraction=4) BigDecimal projection,
        @Positive @Digits(integer=6,fraction=6) BigDecimal sectionArea,
        @Positive @Digits(integer=6,fraction=4) BigDecimal unitLength,
        @NotNull @PositiveOrZero Long expectedRevision,
        @NotEmpty @Size(max=50) List<@NotNull @Valid Segment> segments) {}

    public record Support(Long levelId, Long wallId, Long surfaceId, Integer edgeNumber, Face face,
        String name, BigDecimal length, BigDecimal startX, BigDecimal startY, BigDecimal endX, BigDecimal endY) {}

    public record Run(Segment segment, BigDecimal startX, BigDecimal startY, BigDecimal endX, BigDecimal endY) {}
    public record Trim(long id, long roomId, long levelId, String name, Kind kind, String profile,
        BigDecimal mountingHeight, BigDecimal sectionHeight, BigDecimal projection, BigDecimal sectionArea,
        BigDecimal unitLength, long revision, BigDecimal length, List<Run> runs, List<String> pending) {}
    public record Inventory(List<Support> supports, List<Trim> trims) {}
    private record Placement(Segment segment, BigDecimal height) {}
    private record Reference(Long wall, Long surface, Integer edge, Face face) {}
    private record Geometry(Support support, PlanGeometry.Edge edge, BigDecimal start) {}

    private final JdbcTemplate db;
    private final ProjectLevelService levels;
    private final RoomRepository rooms;
    private final PhysicalWallRepository walls;
    private final HorizontalSurfaceRepository surfaces;
    private final ConstructionElementRepository elements;
    private final QuotationService quotations;
    private final StructuralChangeTracker structural;
    private final RecipeService recipes;

    @Transactional(readOnly = true)
    public Inventory list(long project) {
        var supports = supports(project);
        return new Inventory(supports.values().stream().map(Geometry::support).toList(), stored(project, supports));
    }

    public Trim save(long project, Long id, Input input) {
        var parent = levels.lockProject(project);
        var room = rooms.findById(input.roomId()).filter(r -> r.getProject().getId().equals(project))
            .orElseThrow(() -> invalid("La habitación responsable debe pertenecer a este proyecto."));
        var supports = supports(project);
        var existing = stored(project, supports);
        var current = id == null ? null : existing.stream().filter(t -> t.id() == id).findFirst().orElseThrow(DecorativeTrimService::missing);
        if (input.expectedRevision() != (current == null ? 0 : current.revision())) throw conflict("La moldura cambió. Vuelve a cargar el plano.");
        if (current != null && current.roomId() != room.getId()) throw conflict("Conserva la habitación responsable de la partida.");
        var occupied = new ArrayList<Placement>();
        existing.stream().filter(t -> !Objects.equals(t.id(), id)).forEach(t -> t.runs().forEach(run -> occupied.add(new Placement(run.segment(), t.mountingHeight()))));
        for (Segment segment : input.segments()) {
            var support = supports.get(reference(segment));
            if (support == null || !support.support().levelId().equals(room.getLevel().getId()))
                throw invalid("Cada tramo necesita una cara de muro o un borde de cubierta de la planta activa.");
            if (segment.offset().add(segment.length()).compareTo(support.support().length()) > 0)
                throw invalid("Un tramo rebasa la longitud de su soporte.");
            if (occupied.stream().anyMatch(other -> overlaps(segment, other.segment()) && sameHeight(input.mountingHeight(), other.height())))
                throw conflict("Hay tramos que se solapan en la misma cara o borde.");
            occupied.add(new Placement(segment, input.mountingHeight()));
        }

        var element = current == null ? ConstructionElement.builder().room(room).elementType(ElementType.DECORATIVE_TRIM)
            .unitMeasure(UnitMeasure.M).build() : elements.findById(id).orElseThrow(DecorativeTrimService::missing);
        element.setName((input.kind() == Kind.CORNICE ? "Cornisa: " : "Moldura: ") + input.name().trim());
        BigDecimal length = input.segments().stream().map(Segment::length).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(4);
        element.setQuantity(length);
        BigDecimal area = input.sectionHeight() == null ? null : length.multiply(input.sectionHeight()).setScale(4, RoundingMode.HALF_UP);
        element.setCalculatedArea(area == null || area.signum() == 0 ? null : area);
        elements.saveAndFlush(element);
        long trimId = element.getId();
        if (current == null) {
            element.setGenerationKey("TRIM:" + trimId);
            db.update("""
                INSERT INTO decorative_trims(element_id,kind,profile,mounting_height,section_height,projection,section_area,unit_length)
                VALUES (?,?,?,?,?,?,?,?)
                """, trimId, input.kind().name(), input.profile(), input.mountingHeight(), input.sectionHeight(), input.projection(), input.sectionArea(), input.unitLength());
        } else {
            db.update("""
                UPDATE decorative_trims SET kind=?,profile=?,mounting_height=?,section_height=?,projection=?,section_area=?,unit_length=?,
                    revision=revision+1 WHERE element_id=?
                """, input.kind().name(), input.profile(), input.mountingHeight(), input.sectionHeight(), input.projection(), input.sectionArea(), input.unitLength(), trimId);
            db.update("DELETE FROM decorative_trim_segments WHERE element_id=?", trimId);
        }
        int ordinal = 0;
        for (Segment s : input.segments()) db.update("""
            INSERT INTO decorative_trim_segments(element_id,ordinal,wall_id,surface_id,edge_number,face,start_offset,length)
            VALUES (?,?,?,?,?,?,?,?)
            """, trimId, ordinal++, s.wallId(), s.surfaceId(), s.edgeNumber(), s.face().name(), s.offset(), s.length());
        elements.flush();
        recipes.refreshTrim(trimId);
        structural.changed(parent);
        quotations.recalculateProjectQuotationIfExists(project);
        return stored(project, supports).stream().filter(t -> t.id() == trimId).findFirst().orElseThrow();
    }

    public void delete(long project, long id, long revision) {
        var parent = levels.lockProject(project);
        Trim trim = list(project).trims().stream().filter(t -> t.id() == id).findFirst().orElseThrow(DecorativeTrimService::missing);
        if (trim.revision() != revision) throw conflict("La moldura cambió. Vuelve a cargar el plano.");
        var element = elements.findById(id).orElseThrow(DecorativeTrimService::missing);
        if (elements.existsRecipeUse(id) || !element.getElementMaterials().isEmpty())
            throw conflict("Retira explícitamente los materiales o la receta de la partida antes de eliminar la moldura.");
        db.update("DELETE FROM decorative_trims WHERE element_id=?", id);
        elements.delete(element);
        elements.flush();
        structural.changed(parent);
        quotations.recalculateProjectQuotationIfExists(project);
    }

    private Map<Reference, Geometry> supports(long project) {
        var result = new LinkedHashMap<Reference, Geometry>();
        for (var wall : walls.findByRoomProjectIdOrderById(project)) {
            Room room = wall.getRoom();
            if (room.getPositionX() == null || room.getPositionY() == null) continue;
            var edge = PlanGeometry.roomEdge(room, wall.getSideNumber());
            for (Face face : List.of(Face.FACE_A, Face.FACE_B)) {
                add(result, new Reference(wall.getId(), null, null, face), room.getLevel().getId(),
                    wall.getName(), edge, wall.getOffset(), wall.getLength());
            }
        }
        for (var roof : surfaces.findByProjectIdOrderById(project)) {
            if (roof.getKind() != HorizontalSurface.Kind.ROOF) continue;
            var points = roof.getContour().isEmpty() ? PlanGeometry.rectangle(roof.getBounds()) : roof.getContour();
            for (int i = 0; i < points.size(); i++) {
                var a = points.get(i); var b = points.get((i + 1) % points.size());
                var length = PlanGeometry.distance(Math.hypot(b.getX().subtract(a.getX()).doubleValue(), b.getY().subtract(a.getY()).doubleValue()));
                var edge = new PlanGeometry.Edge(i+1, a.getX(), a.getY(), b.getX(), b.getY(), length, 1);
                add(result, new Reference(null, roof.getId(), i+1, Face.EDGE), roof.getOwnerRoom().getLevel().getId(),
                    roof.getName(), edge, BigDecimal.ZERO, length);
            }
        }
        return result;
    }

    private void add(Map<Reference, Geometry> map, Reference ref, long level, String name, PlanGeometry.Edge edge, BigDecimal offset, BigDecimal length) {
        var a = edge.at(offset); var b = edge.at(offset.add(length));
        map.put(ref, new Geometry(new Support(level, ref.wall(), ref.surface(), ref.edge(), ref.face(), name, length,
            PlanGeometry.distance(a.x), PlanGeometry.distance(a.y), PlanGeometry.distance(b.x), PlanGeometry.distance(b.y)), edge, offset));
    }

    private List<Trim> stored(long project, Map<Reference, Geometry> supports) {
        return db.query("""
            SELECT t.*, e.name,e.quantity,e.room_id,r.level_id FROM decorative_trims t
            JOIN construction_elements e ON e.id=t.element_id JOIN rooms r ON r.id=e.room_id
            WHERE r.project_id=? ORDER BY t.element_id
            """, (rs, row) -> {
            long id = rs.getLong("element_id");
            var segments = db.query("SELECT * FROM decorative_trim_segments WHERE element_id=? ORDER BY ordinal", (s, n) ->
                new Segment(s.getObject("wall_id", Long.class), s.getObject("surface_id", Long.class),
                    s.getObject("edge_number", Integer.class), Face.valueOf(s.getString("face")),
                    s.getBigDecimal("start_offset"), s.getBigDecimal("length")), id);
            var pending = new ArrayList<String>();
            var runs = new ArrayList<Run>();
            for (var segment : segments) {
                var geometry = supports.get(reference(segment));
                if (geometry == null) { pending.add("Revisa el soporte del tramo."); continue; }
                var a = geometry.edge().at(geometry.start().add(segment.offset()));
                var b = geometry.edge().at(geometry.start().add(segment.offset()).add(segment.length()));
                runs.add(new Run(segment, PlanGeometry.distance(a.x), PlanGeometry.distance(a.y), PlanGeometry.distance(b.x), PlanGeometry.distance(b.y)));
            }
            if (rs.getBigDecimal("mounting_height") == null || rs.getBigDecimal("section_height") == null
                || rs.getBigDecimal("projection") == null || rs.getString("profile") == null || rs.getString("profile").isBlank())
                pending.add("Completa la altura, el perfil y la sección.");
            if (recipes.application(id) == null) pending.add("Aplica una receta para presupuestar la partida.");
            if ("CORNICE".equals(rs.getString("kind"))) pending.add("Revisión de soporte y anclaje pendiente.");
            return new Trim(id, rs.getLong("room_id"), rs.getLong("level_id"), rs.getString("name").split(": ", 2)[1],
                Kind.valueOf(rs.getString("kind")), rs.getString("profile"), rs.getBigDecimal("mounting_height"),
                rs.getBigDecimal("section_height"), rs.getBigDecimal("projection"), rs.getBigDecimal("section_area"),
                rs.getBigDecimal("unit_length"), rs.getLong("revision"), rs.getBigDecimal("quantity"), List.copyOf(runs), List.copyOf(pending));
        }, project);
    }

    private static Reference reference(Segment s) { return new Reference(s.wallId(), s.surfaceId(), s.edgeNumber(), s.face()); }

    private static boolean sameHeight(BigDecimal a, BigDecimal b) {
        return a == null || b == null || a.compareTo(b) == 0;
    }

    private static boolean overlaps(Segment a, Segment b) {
        return reference(a).equals(reference(b)) && a.offset().compareTo(b.offset().add(b.length())) < 0
            && b.offset().compareTo(a.offset().add(a.length())) < 0;
    }

    private static ResponseStatusException invalid(String text) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, text); }
    private static ResponseStatusException conflict(String text) { return new ResponseStatusException(HttpStatus.CONFLICT, text); }
    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Moldura no disponible."); }
}
