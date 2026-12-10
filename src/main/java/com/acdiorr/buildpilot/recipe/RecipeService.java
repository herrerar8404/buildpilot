package com.acdiorr.buildpilot.recipe;

import static com.acdiorr.buildpilot.recipe.RecipeModels.*;
import static com.acdiorr.buildpilot.recipe.RecipeCalculator.*;
import com.acdiorr.buildpilot.entity.ConstructionElement;
import com.acdiorr.buildpilot.repository.*;
import com.acdiorr.buildpilot.service.ProjectMutationLock;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional
public class RecipeService {
    private final JdbcTemplate sql;
    private final ObjectMapper json;
    private final MaterialRepository materials;
    private final ConstructionElementRepository elements;
    private final QuotationRepository quotations;
    private final ProjectMutationLock locks;
    private void lockCatalog() { sql.queryForObject("select id from recipe_catalog_lock where id=1 for update",Integer.class); }
    private void expected(long expected,long actual) { if(expected!=actual) throw invalid("La versión cambió; recarga y vuelve a previsualizar antes de guardar."); }
    private <T> T read(String value,Class<T> type) { return json.readValue(value,type); }
    private String write(Object value) { return json.writeValueAsString(value); }
    private String hash(Object value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(write(value).getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    @Transactional(readOnly=true)
    public List<Catalog> catalog() {
        var result=new ArrayList<Catalog>();
        for(var m:materials.findAll()) result.add(new Catalog(m.getId(),Kind.MATERIAL,m.getName(),m.getUnitMeasure().name(),m.getUnitPrice(),Boolean.TRUE.equals(m.getIsActive()),0L));
        result.addAll(sql.query("select * from recipe_resource_catalog order by id",(r,n)->new Catalog(r.getLong("id"),Kind.valueOf(r.getString("kind")),r.getString("name"),r.getString("unit"),r.getBigDecimal("price"),r.getBoolean("active"),r.getLong("revision"))));
        return result;
    }
    public Catalog saveResource(Long id,CatalogInput input) {
        lockCatalog();
        if(input.kind()==Kind.MATERIAL) throw invalid("Los materiales se administran en el catálogo de Materiales.");
        String unit=input.unit().trim().toUpperCase(Locale.ROOT);
        if(id==null) {
            expected(input.expectedRevision(),0);
            id=sql.queryForObject("insert into recipe_resource_catalog(kind,name,unit,price,active,revision) values(?,?,?,?,?,1) returning id",Long.class,input.kind().name(),input.name().trim(),unit,input.price(),input.active());
        } else {
            Long actual=sql.query("select revision from recipe_resource_catalog where id=?",(r,n)->r.getLong(1),id).stream().findFirst().orElseThrow(()->invalid("Concepto inexistente."));
            expected(input.expectedRevision(),actual);
            sql.update("update recipe_resource_catalog set kind=?,name=?,unit=?,price=?,active=?,revision=revision+1 where id=?",input.kind().name(),input.name().trim(),unit,input.price(),input.active(),id);
        }
        Long target=id;
        return catalog().stream().filter(c->c.id().equals(target)&&c.kind()==input.kind()).findFirst().orElseThrow();
    }
    @Transactional(readOnly=true)
    public List<Recipe> recipes() { return sql.query("select id from work_recipes order by id",(r,n)->r.getLong(1)).stream().map(this::recipe).toList(); }
    @Transactional(readOnly=true)
    public Recipe recipe(Long id) {
        var versions=sql.query("select * from work_recipe_versions where recipe_id=? order by version_number desc",(r,n)->new Version(r.getLong("id"),r.getLong("version_number"),read(r.getString("definition"),Definition.class),r.getTimestamp("created_at").toInstant().toString()),id);
        return sql.query("select * from work_recipes where id=?",(r,n)->new Recipe(id,r.getBoolean("active"),r.getLong("revision"),versions),id).stream().findFirst().orElseThrow(()->invalid("Receta inexistente."));
    }
    public Recipe save(Long id,SaveRecipe request) {
        lockCatalog();
        Definition d=normalize(request.definition(),true);
        long number=1;
        if(id==null) {
            expected(request.expectedRevision(),0);
            id=sql.queryForObject("insert into work_recipes(active,revision) values(true,1) returning id",Long.class);
        } else {
            Recipe old=recipe(id); expected(request.expectedRevision(),old.revision());
            if(!old.active()) throw invalid("Reactiva la receta antes de editarla.");
            number=old.versions().get(0).number()+1;
            sql.update("update work_recipes set revision=revision+1 where id=?",id);
        }
        sql.update("insert into work_recipe_versions(recipe_id,version_number,definition) values(?,?,?::jsonb)",id,number,write(d));
        return recipe(id);
    }
    public Recipe activate(Long id,long revision,boolean active) {
        lockCatalog(); expected(revision,recipe(id).revision());
        sql.update("update work_recipes set active=?,revision=revision+1 where id=?",active,id); return recipe(id);
    }
    public Recipe duplicate(Long id) {
        lockCatalog(); var d=recipe(id).versions().get(0).definition();
        // Reuse the saved tariffs deliberately; duplication never reprices old versions.
        return save(null,new SaveRecipe(0L,new Definition(d.name()+" (copia)",d.description(),d.unit(),d.works())));
    }
    private Definition normalize(Definition d,boolean resolvePrices) {
        Set<String> workKeys=new HashSet<>(), resourceKeys=new HashSet<>();
        for(Work w:d.works()) if(!workKeys.add(w.key())) throw invalid("Clave de trabajo repetida: "+w.key());
        var claims=new HashSet<String>();
        var works=new ArrayList<Work>();
        var catalog=catalog();
        for(Work w:d.works()) {
            String wu=w.unit().trim().toUpperCase(Locale.ROOT);
            String required=switch(w.source()){case AREA->"M2";case LENGTH->"ML";case VOLUME->"M3";case PIECES->"PIECE";default->wu;};
            if(!required.equals(wu)) throw invalid("La fuente "+w.source()+" requiere la unidad "+required+".");
            var resources=new ArrayList<Resource>();
            Set<Mode> laborModes=new HashSet<>();
            for(Resource r:w.resources()) {
                if(!resourceKeys.add(r.key())) throw invalid("Clave de recurso repetida: "+r.key());
                Catalog c=catalog.stream().filter(x->x.kind()==r.kind()&&x.id().equals(r.catalogId())).findFirst().orElseThrow(()->invalid("Recurso de catálogo inexistente."));
                if(resolvePrices&&!c.active()) throw invalid("El recurso "+c.name()+" está desactivado.");
                String unit=resolvePrices?c.unit():r.unit();
                if(unit==null||r.price()==null&&!resolvePrices) throw invalid("La aplicación debe conservar unidad y tarifa.");
                if(r.kind()!=Kind.MATERIAL && waste(r).signum()!=0) throw invalid("La merma solo aplica a materiales.");
                if(r.kind()==Kind.MATERIAL && r.mode()!=Mode.CONSUMPTION) throw invalid("Los materiales requieren consumo por unidad de trabajo.");
                if(r.kind()==Kind.LABOR && r.mode()==Mode.CONSUMPTION) throw invalid("La mano de obra requiere destajo o tiempo.");
                if(r.kind()==Kind.LABOR) laborModes.add(r.mode());
                if(r.mode()==Mode.PIECEWORK && !unit.equals(wu)) throw invalid("Destajo debe usar la misma unidad del trabajo; divide trabajos con unidades diferentes.");
                if(r.mode()==Mode.TIME) {
                    if(!Set.of("HOUR","DAY").contains(unit)||r.productivityUnit()==null) throw invalid("Tiempo requiere tarifa HOUR/DAY y unidad de rendimiento explícita.");
                    if(!unit.equals(r.productivityUnit().name())&&r.hoursPerDay()==null) throw invalid("Define las horas de jornada para convertir entre horas y jornadas.");
                }
                if(r.kind()!=Kind.LABOR && !r.covers().isEmpty()) throw invalid("Solo una tarifa de mano de obra puede agrupar trabajos.");
                for(String key:r.covers()) {
                    if(key.equals(w.key())||!workKeys.contains(key)||!claims.add(key)) throw invalid("Trabajo agrupado desconocido o cobrado dos veces: "+key);
                }
                resources.add(new Resource(r.key(),r.kind(),r.catalogId(),r.mode(),r.consumption(),r.waste(),
                        r.price()==null?c.price():r.price(),r.productivityUnit(),r.hoursPerDay(),r.covers(),
                        resolvePrices?c.name():r.name(),unit,resolvePrices?(r.price()==null?"catálogo al guardar":"tarifa explícita al guardar"):r.priceOrigin()));
            }
            if(laborModes.size()>1) throw invalid("No sumes destajo y tiempo para el mismo trabajo; separa los conceptos adicionales.");
            works.add(new Work(w.key(),w.name(),wu,w.source(),w.component(),List.copyOf(resources)));
        }
        for(Work w:works) if(claims.contains(w.key()) && w.resources().stream().anyMatch(r->r.kind()==Kind.LABOR)) throw invalid("La mano de obra de "+w.name()+" ya está incluida en otra tarifa.");
        return new Definition(d.name(),d.description(),d.unit().toUpperCase(Locale.ROOT),List.copyOf(works));
    }
    private ConstructionElement target(Long id,boolean lock) {
        if(lock) locks.lockProject(elements.findProjectIdById(id).orElseThrow(()->invalid("Elemento inexistente.")));
        return elements.findById(id).orElseThrow(()->invalid("Elemento inexistente."));
    }
    private List<Basis> bases(ConstructionElement target,Definition d,List<Binding> bindings,boolean strict) {
        Map<String,Binding> map=new HashMap<>(); Set<String> keys=new HashSet<>();
        d.works().forEach(w->keys.add(w.key()));
        for(Binding b:bindings) if(!keys.contains(b.workKey())||map.put(b.workKey(),b)!=null) throw invalid("Vínculo de cantidad desconocido o repetido.");
        var result=new ArrayList<Basis>();
        for(Work w:d.works()) {
            Binding b=map.get(w.key()); Long id=b==null||b.elementId()==null?target.getId():b.elementId();
            ConstructionElement e=elements.findById(id).orElse(null);
            if(e==null) { if(strict) throw invalid("El elemento fuente #"+id+" ya no existe."); result.add(new Basis(w.key(),id,w.source(),null,"elemento eliminado #"+id)); continue; }
            if(!e.owningProject().getId().equals(target.owningProject().getId())) throw invalid("La fuente debe pertenecer al mismo proyecto.");
            boolean face=e.getWallComponent()!=null&&e.getWallComponent()!=com.acdiorr.buildpilot.entity.PhysicalWall.Component.BODY
                    ||e.getSurfaceComponent()!=null&&e.getSurfaceComponent()!=com.acdiorr.buildpilot.entity.HorizontalSurface.Component.BODY;
            if((e.getWallComponent()!=null||e.getSurfaceComponent()!=null) && face!=(w.component()==Component.FACE_FINISH)) throw invalid("Vincula "+w.name()+" a su cuerpo común o cara de acabado correspondiente.");
            BigDecimal q=null;
            String origin=w.source()+" del elemento #"+id+" ("+e.getName()+")";
            switch(w.source()) {
                case AREA -> q=e.getCalculatedArea()!=null?e.getCalculatedArea():e.getUnitMeasure()!=null&&e.getUnitMeasure().name().equals("M2")?e.getQuantity():null;
                case LENGTH -> q=e.getPhysicalWall()!=null?e.getPhysicalWall().getLength():e.getUnitMeasure()==com.acdiorr.buildpilot.entity.enums.UnitMeasure.M?e.getQuantity():null;
                case VOLUME -> {
                    if (e.getExteriorLevel()!=null) {
                        String measures = e.getElementType()==com.acdiorr.buildpilot.entity.enums.ElementType.STAIR_COMPONENT
                            ? "SELECT volume FROM stair_components WHERE element_id=?" : "SELECT volume FROM sidewalk_components WHERE element_id=?";
                        q=sql.queryForObject(measures,BigDecimal.class,e.getId());
                        break;
                    }
                    if (isTrim(e)) {
                        q = trimMeasure(e.getId(), false);
                        break;
                    }
                    var area=e.getCalculatedArea();
                    if(!face&&area!=null) {
                        if(e.getPhysicalWall()!=null) q=area.multiply(e.getPhysicalWall().getThickness());
                        else if(e.getHorizontalSurface()!=null) q=area.multiply(e.getHorizontalSurface().getThickness());
                        else if(e.getUnitMeasure()!=null&&e.getUnitMeasure().name().equals("M3")) q=e.getQuantity();
                    } else if(e.getUnitMeasure()!=null&&e.getUnitMeasure().name().equals("M3")) q=e.getQuantity();
                }
                case PIECES -> { if (isTrim(e)) q=trimMeasure(e.getId(),true); else if(e.getUnitMeasure()!=null&&Set.of("PIECE","UNIT").contains(e.getUnitMeasure().name())) q=e.getQuantity(); }
                case MANUAL -> { if(b!=null&&b.provenance()!=null&&!b.provenance().isBlank()) { q=b.manualQuantity();origin="Captura manual: "+b.provenance()+"; elemento #"+id; } }
                case STRUCTURAL -> origin="resultado estructural verificado no disponible para "+w.name();
            }
            if(w.source()!=Source.MANUAL && b!=null && b.manualQuantity()!=null) throw invalid("No conviertas una fuente automática en manual sin cambiar su regla explícitamente.");
            result.add(new Basis(w.key(),id,w.source(),q,origin));
        }
        return List.copyOf(result);
    }
    private boolean isTrim(ConstructionElement element) {
        return element.getGenerationKey() != null && element.getGenerationKey().startsWith("TRIM:");
    }

    private BigDecimal trimMeasure(long elementId, boolean pieces) {
        String expression = pieces ? "ceil(e.quantity / t.unit_length)" : "e.quantity * t.section_area";
        return sql.query("SELECT " + expression + " FROM decorative_trims t JOIN construction_elements e ON e.id=t.element_id WHERE e.id=?",
            (rs, row) -> java.util.Optional.ofNullable(rs.getBigDecimal(1)), elementId)
            .stream().findFirst().flatMap(value -> value).orElse(null);
    }

    public void refreshAffected(List<Long> ids) {
        var applications = new LinkedHashSet<Long>();
        for (long id : ids) applications.addAll(sql.queryForList("""
            SELECT element_id FROM work_recipe_applications a WHERE a.element_id=? OR EXISTS
            (SELECT 1 FROM jsonb_array_elements(a.snapshot->'report'->'bases') b WHERE (b->>'elementId')::bigint=?)
            """,Long.class,id,id));
        applications.forEach(this::refreshTrim);
    }

    /** Recalculate derived quantities using the applied definition and its saved prices. */
    public void refreshTrim(long elementId) {
        var previous = application(elementId);
        if (previous == null) return;
        var snapshot = previous.snapshot();
        var newBases = bases(target(elementId, false), snapshot.definition(), snapshot.bindings(), false);
        var updated = new Snapshot(snapshot.versionId(), snapshot.definition(), snapshot.bindings(),
            calculate(snapshot.definition(), newBases), snapshot.adjusted());
        if (!hash(snapshot).equals(hash(updated))) sql.update("""
            UPDATE work_recipe_applications SET snapshot=?::jsonb, revision=revision+1, updated_at=now() WHERE element_id=?
            """, write(updated), elementId);
    }

    @Transactional(readOnly=true)
    public Application application(Long elementId) {
        var rows=sql.query("select * from work_recipe_applications where element_id=?",(r,n)->new Application(elementId,r.getLong("recipe_id"),r.getLong("revision"),read(r.getString("snapshot"),Snapshot.class),List.of()),elementId);
        if(rows.isEmpty()) return null;
        var a=rows.get(0);
        return new Application(a.elementId(),a.recipeId(),a.revision(),a.snapshot(),snapshotPending(elementId,a.snapshot()));
    }
    @Transactional(readOnly=true)
    public List<String> snapshotPending(Long elementId,Snapshot snapshot) {
        var pending=new ArrayList<>(snapshot.report().pending());
        var now=bases(target(elementId,false),snapshot.definition(),snapshot.bindings(),false);
        if(!hash(now).equals(hash(snapshot.report().bases()))) pending.add("Cambió la geometría o procedencia: previsualiza y confirma las cantidades de la receta.");
        return List.copyOf(pending);
    }
    private Preview prepare(Long elementId,Apply request,boolean lock) {
        if(lock) lockCatalog();
        ConstructionElement element=target(elementId,lock);
        Long recipeId=sql.query("select recipe_id from work_recipe_versions where id=?",(r,n)->r.getLong(1),request.versionId()).stream().findFirst().orElseThrow(()->invalid("Versión de receta inexistente."));
        Recipe recipe=recipe(recipeId);
        var previous=application(elementId);
        if(!recipe.active()&&(previous==null||!previous.recipeId().equals(recipeId))) throw invalid("La receta está desactivada; sus aplicaciones anteriores se conservan."); expected(request.expectedRevision(),previous==null?0:previous.revision());
        if(!element.getElementMaterials().isEmpty()) throw invalid("El elemento ya tiene materiales estimados. Conserva o retira esas partidas explícitamente antes de aplicar una receta para evitar duplicados.");
        var quotation=quotations.findByProjectId(element.owningProject().getId());
        if(quotation.isEmpty()||quotation.get().getCoverageScope()==null) throw invalid("Define primero el alcance en Cotizaciones; las recetas usan mano de obra por concepto y conservan aparte el importe global anterior.");
        if(previous==null) for(var entry:quotation.get().getCoverageScope().entries()) {
            if(entry.elementId().equals(elementId) && (entry.labor()!=null&&Boolean.TRUE.equals(entry.labor().required())
                    ||entry.equipment()!=null&&Boolean.TRUE.equals(entry.equipment().required())))
                throw invalid("El elemento ya tiene mano de obra o equipo capturados. Revisa y retira esos conceptos antes de aplicar la receta; después puedes añadir extras explícitos.");
        }
        Definition original=recipe.versions().stream().filter(v->v.id().equals(request.versionId())).findFirst().orElseThrow().definition();
        Definition d=request.adjustment()==null?original:normalize(request.adjustment(),false);
        List<Basis> bases=bases(element,d,request.bindings(),true);
        // A physical component can only belong to one priced recipe application.
        Set<Long> sources=new HashSet<>(); bases.forEach(b->sources.add(b.elementId()));
        for(Long source:sources) if(!elements.findById(source).orElseThrow().getElementMaterials().isEmpty())
            throw invalid("Un componente fuente ya tiene materiales estimados; evita duplicarlos en la receta.");
        var existing=sql.query("select element_id,snapshot from work_recipe_applications a join construction_elements e on e.id=a.element_id left join rooms r on r.id=e.room_id left join project_levels l on l.id=e.exterior_level_id where coalesce(r.project_id,l.project_id)=? and a.element_id<>?",(r,n)->read(r.getString("snapshot"),Snapshot.class),element.owningProject().getId(),elementId);
        for(var s:existing) if(s.report().bases().stream().anyMatch(b->sources.contains(b.elementId()))) throw invalid("Un componente fuente ya está presupuestado en otra receta; evita cobrar dos veces el cuerpo o acabado compartido.");
        Snapshot proposed=new Snapshot(request.versionId(),d,List.copyOf(request.bindings()),calculate(d,bases),!hash(d).equals(hash(original)));
        return new Preview(hash(proposed),proposed,previous);
    }
    @Transactional(readOnly=true)
    public Preview preview(Long elementId,Apply request) { return prepare(elementId,request,false); }
    public Application apply(Long elementId,Apply request) {
        Preview p=prepare(elementId,request,true);
        if(!p.token().equals(request.previewToken())) throw invalid("Previsualiza las diferencias actuales antes de confirmar; los datos cambiaron o falta la confirmación.");
        Long recipeId=sql.queryForObject("select recipe_id from work_recipe_versions where id=?",Long.class,request.versionId());
        sql.update("insert into work_recipe_applications(element_id,recipe_id,version_id,revision,snapshot) values(?,?,?,?,?::jsonb) on conflict(element_id) do update set recipe_id=excluded.recipe_id,version_id=excluded.version_id,revision=excluded.revision,snapshot=excluded.snapshot,updated_at=now()",elementId,recipeId,request.versionId(),request.expectedRevision()+1,write(p.proposed()));
        return application(elementId);
    }
    public void remove(Long elementId,long revision) {
        target(elementId,true); var a=application(elementId);
        if(a==null) throw invalid("No hay receta aplicada."); expected(revision,a.revision());
        sql.update("delete from work_recipe_applications where element_id=?",elementId);
    }
}
