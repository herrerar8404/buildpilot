package com.acdiorr.buildpilot.sidewalk;

import static com.acdiorr.buildpilot.sidewalk.SidewalkGeometry.*;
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
import org.locationtech.jts.geom.Polygon;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Transactional
public class SidewalkService {
    public enum Shape { CONTOUR, PATH }
    public enum Scope { PROPERTY, EXTERIOR }
    public enum Measure { PROJECTED_AREA, DEVELOPED_AREA, VOLUME, LENGTH }
    public record Slope(@NotNull @DecimalMin("0") @Digits(integer=3,fraction=4) BigDecimal percent,
                        @DecimalMin("0") @DecimalMax(value="360",inclusive=false) @Digits(integer=3,fraction=2) BigDecimal direction) {}
    public record Part(@Positive Long id, @NotBlank @Size(max=70) String name, @NotNull Measure measure,
        @Positive @Digits(integer=4,fraction=4) BigDecimal thickness,
        @Positive Integer edge, @DecimalMin("0") @Digits(integer=8,fraction=4) BigDecimal offset,
        @Positive @Digits(integer=8,fraction=4) BigDecimal length,
        @Positive @Digits(integer=4,fraction=6) BigDecimal sectionArea) {}
    public record Input(@NotBlank @Size(max=65) String name, @NotNull @Positive Long levelId,
        @NotNull Shape shape, @NotNull Scope scope, @Size(max=300) String location,
        @Size(min=2,max=100) @NotNull List<@NotNull @Valid Point> points,
        @Positive @Digits(integer=4,fraction=4) BigDecimal width,
        @Digits(integer=6,fraction=4) BigDecimal elevation, @Valid Slope slope,
        @NotNull @Size(max=50) List<@NotNull @Valid Part> parts,
        @NotNull @PositiveOrZero Long expectedRevision, Boolean confirmCurbEdges) {}
    private record Definition(Shape shape, Scope scope, String location, List<Point> points, BigDecimal width,
                              BigDecimal elevation, Slope slope, List<Part> parts) {}
    public record Result(long id, String name, Long levelId, Shape shape, Scope scope, String location, List<Point> points,
        List<Point> outline, BigDecimal width, BigDecimal elevation, Slope slope, BigDecimal projectedArea,
        BigDecimal developedArea, List<Part> parts, long revision, List<String> pending) {}
    public record Preview(List<Point> outline, BigDecimal projectedArea, BigDecimal developedArea, List<String> pending) {}
    private record Metrics(BigDecimal area, BigDecimal length, BigDecimal volume) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ProjectLevelService levels;
    private final RoomRepository rooms;
    private final HorizontalSurfaceRepository surfaces;
    private final ConstructionElementRepository elements;
    private final SidewalkFootprints footprints;
    private final RecipeService recipes;
    private final QuotationService quotes;

    @Transactional(readOnly = true)
    public List<Result> list(long project) {
        return db.query("""
            SELECT s.* FROM sidewalks s JOIN project_levels l ON l.id=s.level_id
            WHERE l.project_id=? ORDER BY s.id
            """, (rs,row) -> {
            var d = json.readValue(rs.getString("definition"), Definition.class);
            var outline = List.of(json.readValue(rs.getString("outline"), Point[].class));
            var shape = polygon(outline);
            return new Result(rs.getLong("id"), rs.getString("name"), rs.getLong("level_id"), d.shape(), d.scope(),
                d.location(), d.points(), outline, d.width(), d.elevation(), d.slope(), round(shape.getArea()),
                developed(shape,d.slope()), d.parts(), rs.getLong("revision"), pending(d.scope(),d.elevation(),d.slope(),d.parts()));
        }, project);
    }

    @Transactional(readOnly = true)
    public Preview preview(long project, Long id, Input input) {
        var level = levels.resolveExisting(project, input.levelId());
        var shape = shape(input);
        validate(level, id, input, shape);
        measures(input, shape);
        return new Preview(outline(shape), round(shape.getArea()), developed(shape,input.slope()),
            pending(input.scope(),input.elevation(),input.slope(),input.parts()));
    }

    public Result save(long project, Long id, Input input) {
        var parent = levels.lockProject(project);
        var level = levels.resolve(parent,input.levelId());
        Result old = id == null ? null : find(project,id);
        if ((old == null ? 0 : old.revision()) != input.expectedRevision()) throw conflict("La banqueta cambió. Recarga antes de guardar.");
        var shape = shape(input);
        validate(level, id, input, shape);
        var metrics = measures(input, shape);
        if (old!=null && old.parts().stream().anyMatch(part -> part.measure()==Measure.LENGTH)
            && !old.outline().equals(outline(shape)) && !Boolean.TRUE.equals(input.confirmCurbEdges()))
            throw conflict("Cambió el contorno. Revisa los bordes de las guarniciones y confirma su nueva ubicación.");
        Set<Long> current = old == null ? Set.of() : old.parts().stream().map(Part::id).collect(java.util.stream.Collectors.toSet());
        var retained = new HashSet<Long>();
        for (Part part : input.parts()) if (part.id() != null && (!current.contains(part.id()) || !retained.add(part.id())))
            throw invalid("Hay partidas repetidas o ajenas a la banqueta.");

        String name = input.name().trim();
        String outlineJson = json.writeValueAsString(outline(shape));
        long sidewalk = id == null ? db.queryForObject("""
            INSERT INTO sidewalks(level_id,name,definition,outline) VALUES (?,?,'{}'::jsonb,?::jsonb) RETURNING id
            """, Long.class, level.getId(), name, outlineJson) : id;
        for (long component : current) if (!retained.contains(component)) removePart(component);
        var saved = new ArrayList<Part>();
        for (int i=0; i<input.parts().size(); i++) saved.add(savePart(sidewalk, level, name, input.parts().get(i), metrics.get(i), i));
        var definition = new Definition(input.shape(), input.scope(), input.location(), input.points(), input.width(),
            input.elevation(), input.slope(), saved);
        db.update("""
            UPDATE sidewalks SET level_id=?, name=?, definition=?::jsonb, outline=?::jsonb, revision=? WHERE id=?
            """, level.getId(), name, json.writeValueAsString(definition), outlineJson, old == null ? 1 : old.revision()+1, sidewalk);
        elements.flush();
        recipes.refreshAffected(saved.stream().map(Part::id).toList());
        quotes.recalculateProjectQuotationIfExists(project);
        return find(project,sidewalk);
    }

    public void delete(long project, long id, long revision) {
        levels.lockProject(project);
        var current = find(project,id);
        if (current.revision()!=revision) throw conflict("La banqueta cambió. Recarga antes de eliminar.");
        current.parts().forEach(part -> removePart(part.id()));
        db.update("DELETE FROM sidewalks WHERE id=?", id);
        elements.flush();
        quotes.recalculateProjectQuotationIfExists(project);
    }

    private Result find(long project, long id) {
        return list(project).stream().filter(s -> s.id()==id).findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Banqueta no disponible."));
    }

    private Part savePart(long sidewalk, ProjectLevel level, String name, Part part, Metrics metrics, int position) {
        var element = part.id() == null ? new ConstructionElement() : elements.findById(part.id()).orElseThrow();
        element.setExteriorLevel(level);
        boolean curb = part.measure()==Measure.LENGTH;
        element.setElementType(curb ? ElementType.CURB : ElementType.SIDEWALK_LAYER);
        element.setName("Banqueta " + name + " / " + part.name().trim());
        element.setUnitMeasure(curb ? UnitMeasure.M : part.measure()==Measure.VOLUME ? UnitMeasure.M3 : UnitMeasure.M2);
        element.setCalculatedArea(metrics.area());
        element.setQuantity(curb ? metrics.length() : part.measure()==Measure.VOLUME ? metrics.volume() : metrics.area());
        elements.saveAndFlush(element);
        db.update("""
            INSERT INTO sidewalk_components(element_id,sidewalk_id,position,area,length,volume) VALUES (?,?,?,?,?,?)
            ON CONFLICT(element_id) DO UPDATE SET position=excluded.position,area=excluded.area,length=excluded.length,volume=excluded.volume
            """, element.getId(), sidewalk, position, metrics.area(), metrics.length(), metrics.volume());
        return new Part(element.getId(),part.name().trim(),part.measure(),part.thickness(),part.edge(),part.offset(),part.length(),part.sectionArea());
    }

    private void removePart(long id) {
        var element = elements.findById(id).orElseThrow();
        if (elements.existsRecipeUse(id) || !element.getElementMaterials().isEmpty())
            throw conflict("La partida «" + element.getName() + "» tiene materiales o una receta vinculada. Retíralos antes de eliminarla.");
        db.update("DELETE FROM sidewalk_components WHERE element_id=?",id);
        elements.delete(element);
    }

    private static Polygon shape(Input i) {
        return i.shape()==Shape.PATH ? route(i.points(),i.width()) : polygon(i.points());
    }

    private void validate(ProjectLevel level, Long id, Input input, Polygon shape) {
        var project = level.getProject();
        if (input.scope()==Scope.EXTERIOR && (input.location()==null || input.location().isBlank()))
            throw invalid("Indica la ubicación y alcance exterior cuando la obra salga del predio.");
        if (input.scope()==Scope.PROPERTY && project.getLandWidth()!=null && project.getLandLength()!=null) {
            var land = PlanGeometry.shape(new SurfaceRect(BigDecimal.ZERO,BigDecimal.ZERO,project.getLandWidth(),project.getLandLength()),List.of());
            if (!land.covers(shape)) throw invalid("La banqueta sale del predio. Registra el alcance y la ubicación como obra exterior.");
        } else if (input.scope()==Scope.PROPERTY) {
            throw invalid("Completa las medidas del predio o documenta esta banqueta como obra exterior.");
        }
        if (input.slope()!=null && input.slope().percent().signum()>0 && input.slope().direction()==null)
            throw invalid("Indica el rumbo descendente de la pendiente.");
        long projectId = project.getId();
        for (var r : rooms.findByProjectId(projectId)) {
            if (r.getLevel()==null || !r.getLevel().getId().equals(level.getId()) || r.getPositionX()==null || r.getPositionY()==null
                || r.getWidth()==null || r.getLength()==null || PlanGeometry.area(r)==null) continue;
            if (SidewalkFootprints.overlaps(shape, PlanGeometry.polygon(PlanGeometry.global(r))))
                throw conflict("La banqueta se solapa con el espacio «"+r.getName()+"».");
        }
        var footprint = new SidewalkFootprints.Footprint(id==null ? 0 : id,level.getId(),input.name(),shape,input.scope()==Scope.EXTERIOR);
        for (var surface : surfaces.findByProjectIdOrderById(projectId)) if (SidewalkFootprints.overlapsSurface(footprint,surface))
            throw conflict("La banqueta se solapa con la superficie «"+surface.getName()+"». Concilia el componente físico existente.");
        for (var known : footprints.list(projectId)) if (!Objects.equals(known.id(),id) && known.level()==level.getId()
                && SidewalkFootprints.overlaps(shape,known.polygon())) throw conflict("La banqueta se solapa con «"+known.name()+"».");
    }

    private static List<Metrics> measures(Input i, Polygon shape) {
        var outline = outline(shape);
        var projected = round(shape.getArea());
        var developed = developed(shape,i.slope());
        var curbs = new ArrayList<Part>();
        var result = new ArrayList<Metrics>();
        for (var part : i.parts()) {
            if (part.measure()==Measure.LENGTH) {
                if (part.edge()==null || part.edge()>outline.size() || part.offset()==null || part.length()==null)
                    throw invalid("Indica borde, inicio y longitud de cada guarnición.");
                var a = outline.get(part.edge()-1).coordinate();
                var b = outline.get(part.edge()%outline.size()).coordinate();
                var end = part.offset().add(part.length());
                if (end.compareTo(round(a.distance(b)))>0) throw invalid("La guarnición rebasa su borde.");
                if (curbs.stream().anyMatch(other -> other.edge().equals(part.edge()) && part.offset().compareTo(other.offset().add(other.length()))<0
                        && other.offset().compareTo(end)<0)) throw conflict("Dos guarniciones se solapan en el mismo borde.");
                curbs.add(part);
                result.add(new Metrics(null,part.length(), multiply(part.length(),part.sectionArea())));
            } else {
                if (part.edge()!=null || part.offset()!=null || part.length()!=null || part.sectionArea()!=null)
                    throw invalid("Los datos de borde corresponden únicamente a una guarnición.");
                var area = part.measure()==Measure.PROJECTED_AREA ? projected : developed;
                result.add(new Metrics(area,null,multiply(developed,part.thickness())));
            }
        }
        return result;
    }

    private static BigDecimal developed(Polygon p, Slope s) {
        return s==null ? null : round(p.getArea()*Math.hypot(1,s.percent().doubleValue()/100));
    }

    private static BigDecimal multiply(BigDecimal a, BigDecimal b) {
        if (a==null || b==null) return null;
        var q = a.multiply(b).setScale(4,RoundingMode.HALF_UP);
        if (q.signum()==0 || q.precision()-q.scale()>10) throw invalid("La cantidad queda fuera de la precisión disponible.");
        return q;
    }

    private static List<String> pending(Scope scope, BigDecimal elevation, Slope slope, List<Part> parts) {
        var result = new ArrayList<String>();
        if (scope==Scope.EXTERIOR) result.add("El alcance exterior registrado requiere verificar propiedad y autorización para intervenir.");
        if (elevation==null) result.add("Elevación de referencia pendiente.");
        if (slope==null) result.add("Pendiente sin medir. El área desarrollada y el volumen requieren ese dato.");
        if (parts.isEmpty()) result.add("Define las capas o guarniciones que se van a presupuestar.");
        if (parts.stream().anyMatch(p -> p.measure()==Measure.VOLUME && p.thickness()==null))
            result.add("Falta el espesor de una capa medida por volumen.");
        return List.copyOf(result);
    }

    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT,message); }
}
