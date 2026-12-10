package com.acdiorr.buildpilot.stair;

import static com.acdiorr.buildpilot.stair.StairGeometry.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.recipe.RecipeService;
import com.acdiorr.buildpilot.repository.*;
import com.acdiorr.buildpilot.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Transactional
public class StairService {
    public enum Position { INTERIOR, EXTERIOR }
    public enum Work { STRUCTURE, TREADS, LANDINGS, TREAD_FINISH, RISER_FINISH, SOFFIT, HANDRAIL }
    public enum Solution { UNDEFINED, INCLINED_SLAB, PREFABRICATED }
    public record Part(@Positive Long id,@NotNull Work work,@NotBlank @Size(max=50) String name) {}

    public record Input(@NotBlank @Size(max=80) String name,@NotNull @Positive Long fromLevelId,@Positive Long toLevelId,
        @NotNull @Digits(integer=5,fraction=4) BigDecimal fromElevation,@NotNull @Digits(integer=5,fraction=4) BigDecimal toElevation,
        @NotNull Position position,@NotNull @Positive @Digits(integer=3,fraction=4) BigDecimal width,
        @Positive @Digits(integer=3,fraction=6) BigDecimal expectedRiser,@Positive @Digits(integer=3,fraction=4) BigDecimal clearance,
        @NotEmpty @Size(max=6) List<@NotNull @Valid Flight> flights,@NotNull @Size(max=5) List<@NotNull @Valid Landing> landings,
        @NotNull @Size(max=16) List<@NotNull @Positive Long> holeIds,@NotNull Solution solution,
        @Positive @Digits(integer=3,fraction=4) BigDecimal slabThickness,
        @NotNull @Size(max=7) List<@NotNull @Valid Part> parts,@NotNull @PositiveOrZero Long expectedRevision) {}

    public record Saved(long id,long revision,Input input,Model geometry,List<String> pending) {}
    public record Review(Model geometry,List<String> pending) {}
    private record Measures(UnitMeasure unit,BigDecimal area,BigDecimal length,BigDecimal volume,BigDecimal pieces) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ProjectLevelService levels;
    private final HorizontalSurfaceRepository surfaces;
    private final PhysicalWallRepository walls;
    private final ConstructionElementRepository elements;
    private final StairObstacles obstacles;
    private final RecipeService recipes;
    private final StructuralChangeTracker structural;
    private final QuotationService quotes;

    @Transactional(readOnly=true)
    public List<Saved> list(long project) {
        return db.query("SELECT * FROM staircases WHERE project_id=? ORDER BY id",(rs,n)->{
            var input=json.readValue(rs.getString("definition"),Input.class);
            return new Saved(rs.getLong("id"),rs.getLong("revision"),input,json.readValue(rs.getString("geometry"),Model.class),pending(input));
        },project);
    }

    @Transactional(readOnly=true)
    public Review preview(long project,Long id,Input input) {
        if(id!=null) find(project,id);
        var from=levels.resolveExisting(project,input.fromLevelId());
        var to=input.toLevelId()==null?null:levels.resolveExisting(project,input.toLevelId());
        Model model=check(project,id,from,to,input);
        return new Review(model,pending(input));
    }

    public Saved save(long project,Long id,Input input) {
        var owner=levels.lockProject(project);
        var from=levels.resolve(owner,input.fromLevelId());
        var to=input.toLevelId()==null?null:levels.resolve(owner,input.toLevelId());
        var old=id==null?null:find(project,id);
        if ((old==null?0:old.revision())!=input.expectedRevision()) throw conflict("La escalera cambió. Vuelve a cargar el plano.");
        if (old!=null && !old.input().fromLevelId().equals(input.fromLevelId()))
            throw conflict("Conserva la planta responsable de las partidas. Puedes cambiar la llegada.");
        Model model=check(project,id,from,to,input);
        Map<Long,Work> oldParts=new HashMap<>();
        if (old!=null) old.input().parts().forEach(p->oldParts.put(p.id(),p.work()));
        Set<Long> retained=new HashSet<>();
        for(var part:input.parts()) if (part.id()!=null && (oldParts.get(part.id())!=part.work() || !retained.add(part.id())))
            throw invalid("Una partida existente solo puede conservar su tipo original y pertenecer a esta escalera.");
        long stair=id==null ? db.queryForObject("""
            INSERT INTO staircases(project_id,from_level_id,to_level_id,name,definition,geometry)
            VALUES (?,?,?,?,'{}'::jsonb,'{}'::jsonb) RETURNING id
            """,Long.class,project,from.getId(),input.toLevelId(),input.name().trim()) : id;
        oldParts.keySet().stream().filter(part->!retained.contains(part)).forEach(this::removePart);
        var saved=new ArrayList<Part>();
        for(var part:input.parts()) saved.add(savePart(stair,from,input,part,metrics(input,model,part.work())));
        long revision=old==null?1:old.revision()+1;
        var definition=new Input(input.name().trim(),input.fromLevelId(),input.toLevelId(),input.fromElevation(),input.toElevation(),input.position(),
            input.width(),input.expectedRiser(),input.clearance(),input.flights(),input.landings(),input.holeIds(),input.solution(),input.slabThickness(),saved,revision);
        db.update("""
            UPDATE staircases SET name=?,to_level_id=?,definition=?::jsonb,geometry=?::jsonb,revision=? WHERE id=?
            """,definition.name(),definition.toLevelId(),json.writeValueAsString(definition),json.writeValueAsString(model),revision,stair);
        db.update("DELETE FROM stair_hole_links WHERE stair_id=?",stair);
        db.update("DELETE FROM stair_landing_links WHERE stair_id=?",stair);
        for (long hole:input.holeIds()) db.update("INSERT INTO stair_hole_links(stair_id,hole_id) VALUES (?,?)",stair,hole);
        for (long surface:input.landings().stream().map(Landing::sharedSurfaceId).filter(Objects::nonNull).distinct().toList())
            db.update("INSERT INTO stair_landing_links(stair_id,surface_id) VALUES (?,?)",stair,surface);
        elements.flush(); recipes.refreshAffected(saved.stream().map(Part::id).toList());
        structural.changed(owner); quotes.recalculateProjectQuotationIfExists(project);
        return new Saved(stair,revision,definition,model,pending(input));
    }

    public void delete(long project,long id,long revision) {
        var owner=levels.lockProject(project);
        var current=find(project,id);
        if(current.revision()!=revision) throw conflict("La escalera cambió. Vuelve a cargar el plano.");
        for(var part:current.input().parts()) removePart(part.id());
        db.update("DELETE FROM staircases WHERE id=?",id);
        elements.flush(); structural.changed(owner); quotes.recalculateProjectQuotationIfExists(project);
    }

    private Saved find(long project,long id) {
        return list(project).stream().filter(stair->stair.id()==id).findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Escalera no disponible."));
    }

    private Model check(long project,Long id,ProjectLevel from,ProjectLevel to,Input i) {
        if (i.position()==Position.INTERIOR && (from.getElevation()==null || from.getElevation().subtract(i.fromElevation()).abs().doubleValue()>EPS))
            throw conflict("La cota de arranque debe coincidir con la planta de referencia.");
        if (to!=null && (to.getElevation()==null || to.getElevation().subtract(i.toElevation()).abs().doubleValue()>EPS))
            throw conflict("La cota de llegada debe coincidir con la planta de destino.");
        if (i.parts().stream().map(Part::work).distinct().count()!=i.parts().size())
            throw invalid("Cada tipo de trabajo se presupuesta una vez por escalera.");
        var model=build(i.fromElevation(),i.toElevation(),i.width(),i.expectedRiser(),i.flights(),i.landings());
        if (i.parts().stream().anyMatch(p->p.work()==Work.LANDINGS)
            && model.landings().stream().noneMatch(p->p.sharedSurfaceId()==null))
            throw invalid("La partida de descansos requiere un descanso independiente. Los descansos compartidos se presupuestan como losa.");
        var existing=obstacles.list(project);
        var footprints=shapes(model);
        for(var other:existing) if(!Objects.equals(id,other.id()) && verticalOverlap(model,other.model()))
            for(var shape:footprints) for(var obstacle:shapes(other.model())) if (shape.relate(obstacle,"T********"))
                throw conflict("La escalera se solapa con «"+other.name()+"».");
        var parent=from.getProject();
        if(i.position()==Position.INTERIOR && parent.getLandWidth()!=null && parent.getLandLength()!=null) {
            var bounds=polygon(rect(BigDecimal.ZERO,BigDecimal.ZERO,parent.getLandWidth(),parent.getLandLength()));
            for(var shape:footprints) if(!bounds.covers(shape)) throw conflict("La escalera interior rebasa el terreno definido.");
        }
        var slabList=surfaces.findByProjectIdOrderById(project);
        var requested=new HashSet<>(i.holeIds());
        if(requested.size()!=i.holeIds().size()) throw invalid("No repitas los huecos seleccionados.");
        var used=new HashSet<Long>();
        var current=new StairObstacles.Stored(id==null?0:id,i.name(),i.clearance(),i.holeIds(),model);
        for(var pad:model.landings()) if(pad.sharedSurfaceId()!=null && slabList.stream().noneMatch(s->s.getId().equals(pad.sharedSurfaceId())))
            throw invalid("El descanso debe vincularse con una losa de este proyecto.");
        for(var slab:slabList) used.addAll(StairObstacles.checkSurface(current,slab));
        if(!used.containsAll(requested)) throw invalid("Selecciona únicamente huecos que resuelvan una interferencia de esta escalera.");
        for(var wall:walls.findByRoomProjectIdOrderById(project)) StairObstacles.checkWall(current,wall);
        return model;
    }

    private static boolean verticalOverlap(Model a,Model b) {
        return a.flights().get(0).base().compareTo(b.flights().get(b.flights().size()-1).top())<0
            && b.flights().get(0).base().compareTo(a.flights().get(a.flights().size()-1).top())<0;
    }

    private static List<Polygon> shapes(Model model) {
        var shapes=new ArrayList<Polygon>();
        model.flights().forEach(f->shapes.add(polygon(f.contour())));
        model.landings().forEach(p->shapes.add(polygon(p.contour())));
        return shapes;
    }

    private Part savePart(long stair,ProjectLevel from,Input input,Part part,Measures m) {
        var e=part.id()==null?new ConstructionElement():elements.findById(part.id()).orElseThrow();
        e.setExteriorLevel(from); e.setElementType(ElementType.STAIR_COMPONENT);
        e.setName("Escalera "+input.name().trim()+" / "+part.name().trim()); e.setUnitMeasure(m.unit()); e.setCalculatedArea(m.area());
        e.setQuantity(switch(m.unit()){case M -> m.length(); case M3 -> m.volume(); case PIECE -> m.pieces(); default -> m.area();});
        elements.saveAndFlush(e);
        db.update("""
            INSERT INTO stair_components(element_id,stair_id,area,length,volume,pieces) VALUES (?,?,?,?,?,?)
            ON CONFLICT(element_id) DO UPDATE SET area=excluded.area,length=excluded.length,volume=excluded.volume,pieces=excluded.pieces
            """,e.getId(),stair,m.area(),m.length(),m.volume(),m.pieces());
        return new Part(e.getId(),part.work(),part.name().trim());
    }

    private void removePart(long id) {
        var e=elements.findById(id).orElseThrow();
        if(elements.existsRecipeUse(id) || !e.getElementMaterials().isEmpty())
            throw conflict("Retira la receta o los materiales de «"+e.getName()+"» antes de eliminar esa partida.");
        db.update("DELETE FROM stair_components WHERE element_id=?",id);
        elements.delete(e);
    }

    private static Measures metrics(Input i,Model m,Work work) {
        double width=i.width().doubleValue();
        double run=m.flights().stream().mapToDouble(f->f.goingLength().doubleValue()).sum();
        double slope=m.flights().stream().mapToDouble(f->f.inclinedLength().doubleValue()).sum();
        double pads=m.landings().stream().filter(p->p.sharedSurfaceId()==null).mapToDouble(p->polygon(p.contour()).getArea()).sum();
        double thickness=i.slabThickness()==null?0:i.slabThickness().doubleValue();
        return switch(work) {
            case STRUCTURE -> {
                // Losa de espesor normal sobre el plano inclinado, con cuñas medidas de peldaños.
                double volume=thickness*(slope*width+pads)+run*width*m.riserHeight().doubleValue()/2;
                yield new Measures(UnitMeasure.M3,null,null,i.solution()==Solution.INCLINED_SLAB&&thickness>0?positive(volume):null,null);
            }
            case TREADS -> new Measures(UnitMeasure.PIECE,null,null,null,BigDecimal.valueOf(m.treadCount()));
            case LANDINGS -> new Measures(UnitMeasure.M2,positive(pads),null,null,null);
            case TREAD_FINISH -> new Measures(UnitMeasure.M2,positive(run*width),null,null,null);
            case RISER_FINISH -> new Measures(UnitMeasure.M2,positive(width*m.rise().doubleValue()),null,null,null);
            case SOFFIT -> new Measures(UnitMeasure.M2,positive(slope*width+pads),null,null,null);
            case HANDRAIL -> new Measures(UnitMeasure.M,null,positive(slope),null,null);
        };
    }

    private static BigDecimal positive(double n) { var q=round(n); return q.signum()>0?q:null; }

    private static List<String> pending(Input i) {
        var warnings=new ArrayList<String>();
        if(i.clearance()==null) warnings.add("Altura libre pendiente. Captura la distancia a comprobar contra las losas modeladas.");
        warnings.add("Comprobación limitada a la geometría y obstáculos modelados. Revisión de apoyos y seguridad pendiente.");
        if(i.parts().stream().anyMatch(p->p.work()==Work.STRUCTURE) && (i.solution()!=Solution.INCLINED_SLAB || i.slabThickness()==null))
            warnings.add("Volumen estructural pendiente: define la solución y su espesor o una base manual en la receta.");
        if(i.parts().isEmpty()) warnings.add("Define los trabajos que quieres presupuestar.");
        return List.copyOf(warnings);
    }
}
