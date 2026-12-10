package com.acdiorr.buildpilot.operations;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.ElementMaterial;
import com.acdiorr.buildpilot.repository.*;
import com.acdiorr.buildpilot.service.*;
import com.acdiorr.buildpilot.recipe.RecipeService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.*;
import java.math.*;
import java.security.*;
import java.util.*;
import static com.acdiorr.buildpilot.recipe.RecipeCalculator.invalid;

@Service @RequiredArgsConstructor @Transactional
public class EstimateOperationsService {
    private final JdbcTemplate sql;
    private final ObjectMapper json;
    private final ProjectRepository projects;
    private final ConstructionElementRepository elements;
    private final ElementMaterialRepository materials;
    private final ElementMaterialService materialService;
    private final ConstructionElementService elementService;
    private final PhysicalWallService walls;
    private final HorizontalSurfaceService surfaces;
    private final RecipeService recipes;
    private final QuotationService quotes;
    public enum Target { ELEMENT, WALL, SURFACE, MATERIAL, RECIPE }
    public record DeleteRequest(@NotNull Target kind,@NotNull @Positive Long id,@Size(max=64) String token) {}
    public record Impact(String token,Target kind,Long id,List<String> rooms,List<Long> elementIds,List<String> effects) {}
    public record RepriceRequest(@NotEmpty @Size(max=500) List<@NotNull @Positive Long> lineIds,
        boolean replaceManualQuantities,boolean useCatalogPrices,@Size(max=64) String token) {}
    public record Change(Long lineId,String name,String quantityMode,BigDecimal oldQuantity,BigDecimal newQuantity,
        BigDecimal oldCost,BigDecimal newCost,String provenance) {}
    public record RepricePreview(String token,List<Change> changes,List<String> warnings) {}
    private String hash(Object o) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(o)));}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
    private void lock(Long id){projects.findLockedById(id).orElseThrow(()->invalid("Proyecto inexistente."));}
    private List<Long> affected(Long project,DeleteRequest r) {
        String where=switch(r.kind()){
            case ELEMENT,RECIPE->"e.id=?";
            case WALL->"e.physical_wall_id=?";
            case SURFACE->"e.horizontal_surface_id=?";
            case MATERIAL->"e.id in (select construction_element_id from element_materials where id=?)";
        };
        var ids=sql.query("select e.id from construction_elements e left join rooms r on r.id=e.room_id left join project_levels l on l.id=e.exterior_level_id where coalesce(r.project_id,l.project_id)=? and "+where+" order by e.id",(rs,n)->rs.getLong(1),project,r.id());
        if(ids.isEmpty()) throw invalid("No existe ese elemento en el proyecto seleccionado.");return ids;
    }
    @Transactional(readOnly=true)
    public Impact deletePreview(Long project,DeleteRequest r) {
        List<Long> ids=affected(project,r);
        var state=new ArrayList<Object>();var rooms=new TreeSet<String>();var effects=new ArrayList<String>();
        for(Long id:ids){
            var e=elements.findById(id).orElseThrow();
            rooms.add(e.getRoom()==null ? e.getExteriorLevel().getName()+" / Obra exterior" : e.getRoom().getLevel().getName()+" / "+e.getRoom().getName());
            state.add(List.of(e.getId(),e.getName(),String.valueOf(e.getQuantity()),String.valueOf(e.getCalculatedArea()),e.getRoom()==null ? -e.getExteriorLevel().getId() : e.getRoom().getId()));
            state.add(sql.queryForList("select id,required_quantity,final_quantity,calculated_cost,quantity_mode,quantity_provenance,unit_price_override from element_materials where construction_element_id=? order by id",id));
            var app=recipes.application(id);if(app!=null){state.add(app);effects.add("Se retirará la aplicación de receta de "+e.getName()+" con sus recursos y ajustes.");}
            if(e.getPhysicalWall()!=null&&e.getPhysicalWall().getSharedRoom()!=null) effects.add("El muro se comparte con "+e.getPhysicalWall().getSharedRoom().getName()+"; el cuerpo común tiene asignación única.");
        }
        var dependent=sql.query("select element_id,snapshot::text from work_recipe_applications",(rs,n)->Map.entry(rs.getLong(1),rs.getString(2))).stream()
            .filter(a->ids.stream().anyMatch(id->a.getValue().matches("(?s).*\\\"elementId\\\"\\s*:\\s*"+id+"\\s*[,}].*"))).toList();
        state.add(dependent);
        if(!dependent.isEmpty()) effects.add("Las recetas que utilicen estos componentes como fuente quedarán pendientes si su fuente se elimina.");
        effects.add("La cotización de trabajo se recalcula y revisa su cobertura; las versiones comerciales guardadas permanecen intactas.");
        effects.add("No se certifica validez estructural; una eliminación geométrica invalida los resultados dependientes.");
        return new Impact(hash(List.of(r.kind(),r.id(),state)),r.kind(),r.id(),List.copyOf(rooms),ids,List.copyOf(effects));
    }
    public void delete(Long project,DeleteRequest r) {
        lock(project);Impact impact=deletePreview(project,r);
        if(!impact.token().equals(r.token())) throw invalid("Revisa y confirma los efectos actuales antes de eliminar.");
        var e=elements.findById(impact.elementIds().get(0)).orElseThrow();
        switch(r.kind()) {
            case ELEMENT->elementService.deleteConstructionElement(r.id());
            case MATERIAL->materialService.deleteElementMaterial(r.id());
            case RECIPE->{var a=recipes.application(r.id());if(a==null)throw invalid("No hay receta aplicada.");recipes.remove(r.id(),a.revision());}
            case WALL->walls.delete(e.getPhysicalWall().getRoom().getId(),r.id(),true);
            case SURFACE->surfaces.delete(project,r.id(),true);
        }
        elements.flush();quotes.recalculateProjectQuotationIfExists(project);
    }
    @Transactional(readOnly=true)
    public RepricePreview repricePreview(Long project,RepriceRequest r) {
        if(new HashSet<>(r.lineIds()).size()!=r.lineIds().size()) throw invalid("No repitas partidas.");
        var changes=new ArrayList<Change>();var warnings=new ArrayList<String>();
        for(Long id:r.lineIds()) {
            var line=materials.findById(id).orElseThrow(()->invalid("Partida inexistente."));
            if(!line.getConstructionElement().owningProject().getId().equals(project)) throw invalid("Una partida pertenece a otro proyecto.");
            BigDecimal q=line.getRequiredQuantity();
            if(!line.isManualQuantity()||r.replaceManualQuantities()) {
                if(line.getPerformancePerM2()==null||line.getConstructionElement().getCalculatedArea()==null) throw invalid("Falta área o rendimiento para reemplazar la cantidad manual de "+line.getMaterial().getName()+"; conserva la captura o define su regla.");
                q=line.getConstructionElement().getCalculatedArea().multiply(line.getPerformancePerM2()).setScale(4,RoundingMode.HALF_UP);
            }else warnings.add("Se conserva cantidad manual de "+line.getMaterial().getName()+": "+line.getQuantityProvenance());
            BigDecimal price=r.useCatalogPrices()||line.getUnitPriceOverride()==null?line.getMaterial().getUnitPrice():line.getUnitPriceOverride();
            BigDecimal finalQ=q.multiply(BigDecimal.ONE.add((line.getWastePercentage()==null?BigDecimal.ZERO:line.getWastePercentage()).movePointLeft(2))).setScale(4,RoundingMode.HALF_UP);
            changes.add(new Change(id,line.getMaterial().getName(),line.isManualQuantity()&&!r.replaceManualQuantities()?"MANUAL":"AUTO",line.getRequiredQuantity(),q,line.getCalculatedCost(),finalQ.multiply(price).setScale(2,RoundingMode.HALF_UP),String.valueOf(line.getQuantityProvenance())));
        }
        return new RepricePreview(hash(List.of(changes,r.replaceManualQuantities(),r.useCatalogPrices())),List.copyOf(changes),List.copyOf(warnings));
    }
    public RepricePreview reprice(Long project,RepriceRequest r) {
        lock(project);var preview=repricePreview(project,r);
        if(!preview.token().equals(r.token())) throw invalid("Previsualiza y confirma las diferencias actuales antes de regenerar.");
        for(var c:preview.changes()) {
            var old=materials.findById(c.lineId()).orElseThrow();
            materialService.updateElementMaterial(c.lineId(),ElementMaterialRequestDto.builder().requiredQuantity(c.newQuantity()).performancePerM2(old.getPerformancePerM2())
                .wastePercentage(old.getWastePercentage()).notes(old.getNotes()).quantityMode(ElementMaterial.QuantityMode.valueOf(c.quantityMode()))
                .quantityProvenance(c.quantityMode().equals("MANUAL")?old.getQuantityProvenance():"Área y rendimiento confirmados al regenerar")
                .useCatalogPrice(r.useCatalogPrices()).build());
        }
        materials.flush();quotes.recalculateProjectQuotationIfExists(project);return preview;
    }
}
