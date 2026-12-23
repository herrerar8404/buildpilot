package com.acdiorr.buildpilot.history;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.ElementMaterial;
import com.acdiorr.buildpilot.recipe.RecipeModels;
import com.acdiorr.buildpilot.repository.*;
import com.acdiorr.buildpilot.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.security.*;
import java.util.*;
import static com.acdiorr.buildpilot.recipe.RecipeCalculator.invalid;

@Service @RequiredArgsConstructor @Transactional
public class QuotationHistoryService {
    private final JdbcTemplate sql;
    private final ObjectMapper json;
    private final ProjectRepository projects;
    private final QuotationRepository quotations;
    private final ElementMaterialRepository materials;
    private final ConstructionElementRepository elements;
    private final QuotationService quotes;
    private final QuotationPdfService pdf;
    private final StructuralRevisionService structure;
    private final com.acdiorr.buildpilot.recipe.RecipeService recipes;
    private final jakarta.persistence.EntityManager em;
    private final com.acdiorr.buildpilot.access.Collaboration collaboration;
    public record Owner(String id,String name,long revision) {}
    public record OwnerInput(@NotBlank @Size(max=120) String name,@Min(1) long expectedRevision) {}
    public record MaterialInput(Long elementId,Long materialId,BigDecimal quantity,BigDecimal performance,
        BigDecimal waste,BigDecimal finalQuantity,BigDecimal cost,String mode,String provenance,
        BigDecimal overridePrice,BigDecimal estimatedPrice,BigDecimal basisArea,String notes) {}
    public record StructureRef(Long id,Long number,String hash,boolean stale,String execution,String verification,String review) {}
    public record Snapshot(int schemaVersion,QuotationResponseDto quotation,List<MaterialInput> materials,
        Map<String,Object> project,StructureRef structure) {}
    public record Version(Long id,long number,String authorId,String authorName,String note,String createdAt,
        String pdfSha256,Snapshot snapshot) {}
    public record Preview(String token,long expectedNumber,Owner owner,Snapshot snapshot) {}
    public record Save(@NotBlank @Size(max=2000) String note,@PositiveOrZero long expectedNumber,@NotBlank @Size(max=64) String token) {}
    public record Difference(String field,String before,String after,String change) {}
    public record Restore(@NotBlank @Size(max=2000) String reason,@NotBlank @Size(max=64) String token) {}
    public record RestorePreview(String token,List<Difference> differences,List<String> effects) {}
    private String write(Object o){return json.writeValueAsString(o);}
    private <T>T read(String s,Class<T> type){return json.readValue(s,type);}
    private Object ordered(Object value) {
        if(value instanceof Map<?,?> m){var sorted=new TreeMap<String,Object>();m.forEach((k,v)->sorted.put(k.toString(),ordered(v)));return sorted;}
        if(value instanceof List<?> l)return l.stream().map(this::ordered).toList();
        if(value instanceof Number n)return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
        return value;
    }
    private String hash(Object o){return sha(write(ordered(read(write(o),Object.class))).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    private String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
    private void project(Long id){if(!projects.existsById(id))throw invalid("Proyecto inexistente.");}
    private void lock(Long id){projects.findLockedById(id).orElseThrow(()->invalid("Proyecto inexistente."));}
    @Transactional(readOnly=true)
    public Owner owner(){
        String username = collaboration.currentUsername();
        if (username != null) {
            String id = java.util.UUID.nameUUIDFromBytes(("buildpilot-account:" + username)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            return new Owner(id, username, 0);
        }
        return sql.queryForObject("select * from commercial_owner where singleton=1",(r,n)->new Owner(r.getString("owner_id"),r.getString("display_name"),r.getLong("revision")));}
    public Owner saveOwner(OwnerInput r){
        if (collaboration.currentUsername() != null)
            throw invalid("El autor de las versiones se toma de la cuenta autenticada.");
        sql.queryForObject("select singleton from commercial_owner where singleton=1 for update",Integer.class);
        Owner o=owner();if(o.revision()!=r.expectedRevision())throw invalid("La identidad local cambió; recarga antes de guardar.");
        sql.update("update commercial_owner set display_name=?,revision=revision+1 where singleton=1",r.name().trim());return owner();
    }
    private Owner identified(){var o=owner();if(o.name().isBlank())throw invalid("Configura el nombre del propietario local antes de guardar versiones comerciales. No habilita colaboradores ni revisión profesional.");return o;}
    private long last(Long id){return sql.queryForObject("select coalesce(max(version_number),0) from quotation_versions where project_id=?",Long.class,id);}
    @SuppressWarnings("unchecked")
    private Snapshot capture(Long id){
        var q=quotes.getByProject(id);q.setUpdatedAt(null);
        var inputs=materials.findForQuotation(id).stream().map(m->new MaterialInput(m.getConstructionElement().getId(),m.getMaterial().getId(),m.getRequiredQuantity(),m.getPerformancePerM2(),m.getWastePercentage(),m.getFinalQuantity(),m.getCalculatedCost(),m.getQuantityMode().name(),m.getQuantityProvenance(),m.getUnitPriceOverride(),m.getEstimatedUnitPrice(),m.getBasisArea(),m.getNotes())).toList();
        Map<String,Object> project=read(sql.queryForObject("select row_to_json(p)::text from projects p where id=?",String.class,id),Map.class);
        var revisions=structure.list(id);StructureRef ref=null;
        if(!revisions.isEmpty()){var r=revisions.get(0);ref=new StructureRef(r.id(),r.revisionNumber(),r.snapshotHash(),r.stale(),r.executionState(),r.verificationState(),r.reviewState());}
        return new Snapshot(1,q,inputs,project,ref);
    }
    public Preview preview(Long id){lock(id);Owner o=identified();Snapshot s=capture(id);long n=last(id);return new Preview(hash(List.of(s,o,n)),n,o,s);}
    public Version save(Long id,Save request){
        sql.queryForObject("select singleton from commercial_owner where singleton=1 for update",Integer.class);lock(id);
        var p=preview(id);if(request.expectedNumber()!=p.expectedNumber()||!request.token().equals(p.token()))throw invalid("El presupuesto, autor o historial cambió; revisa la versión actual antes de guardarla.");
        byte[] bytes=commercialPdf(pdf.generateQuotationPdf(id),p.expectedNumber()+1,p.owner(),request.note(),p.snapshot());
        sql.update("insert into quotation_versions(project_id,version_number,snapshot,author_id,author_name,note,pdf,pdf_sha256) values(?,?,?::jsonb,?,?,?,?,?)",id,p.expectedNumber()+1,write(p.snapshot()),p.owner().id(),p.owner().name(),request.note().trim(),bytes,sha(bytes));
        collaboration.auditCurrent(id, "ISSUE_QUOTATION", "v" + (p.expectedNumber()+1));
        return get(id,p.expectedNumber()+1);
    }
    private byte[] commercialPdf(byte[] budget,long number,Owner owner,String note,Snapshot snapshot) {
        try(var cover=new java.io.ByteArrayOutputStream();var output=new java.io.ByteArrayOutputStream()) {
            try(var document=new com.itextpdf.layout.Document(new com.itextpdf.kernel.pdf.PdfDocument(new com.itextpdf.kernel.pdf.PdfWriter(cover)))) {
                document.add(new com.itextpdf.layout.element.Paragraph("BuildPilot - Cotización comercial v"+number).setBold().setFontSize(18));
                document.add(new com.itextpdf.layout.element.Paragraph("Proyecto: "+snapshot.quotation().getProjectName()));
                document.add(new com.itextpdf.layout.element.Paragraph("Autor: "+owner.name()));
                document.add(new com.itextpdf.layout.element.Paragraph("Emisión: "+java.time.ZonedDateTime.now(java.time.ZoneId.of("America/Mexico_City")).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z"))));
                document.add(new com.itextpdf.layout.element.Paragraph("Nota: "+note));
                document.add(new com.itextpdf.layout.element.Paragraph(snapshot.quotation().getCoverage().complete()?"Completa únicamente dentro del alcance guardado":"Cotización preliminar"));
                document.add(new com.itextpdf.layout.element.Paragraph("Guardar esta versión no implica aprobación del cliente ni revisión estructural profesional."));
            }
            try(var target=new com.itextpdf.kernel.pdf.PdfDocument(new com.itextpdf.kernel.pdf.PdfWriter(output));
                var first=new com.itextpdf.kernel.pdf.PdfDocument(new com.itextpdf.kernel.pdf.PdfReader(new java.io.ByteArrayInputStream(cover.toByteArray())));
                var second=new com.itextpdf.kernel.pdf.PdfDocument(new com.itextpdf.kernel.pdf.PdfReader(new java.io.ByteArrayInputStream(budget)))) {
                var merger=new com.itextpdf.kernel.utils.PdfMerger(target);merger.merge(first,1,first.getNumberOfPages());merger.merge(second,1,second.getNumberOfPages());
            }
            return output.toByteArray();
        }catch(java.io.IOException ex){throw new IllegalStateException("No se pudo conservar el PDF comercial.",ex);}
    }
    @Transactional(readOnly=true)
    public List<Version> list(Long id){project(id);return sql.query("select id,version_number,author_id,author_name,note,created_at,pdf_sha256,snapshot::text from quotation_versions where project_id=? order by version_number desc",(r,n)->new Version(r.getLong("id"),r.getLong("version_number"),r.getString("author_id"),r.getString("author_name"),r.getString("note"),r.getTimestamp("created_at").toInstant().toString(),r.getString("pdf_sha256"),read(r.getString("snapshot"),Snapshot.class)),id);}
    @Transactional(readOnly=true)
    public Version get(Long id,long number){return list(id).stream().filter(v->v.number()==number).findFirst().orElseThrow(()->invalid("La versión comercial no pertenece a este proyecto."));}
    @Transactional(readOnly=true)
    public byte[] download(Long id,long number){get(id,number);return sql.queryForObject("select pdf from quotation_versions where project_id=? and version_number=?",byte[].class,id,number);}
    private String decimal(BigDecimal n){return n==null?"Pendiente":n.stripTrailingZeros().toPlainString();}
    private Map<String,String> flatten(Snapshot s){
        var out=new TreeMap<String,String>();var q=s.quotation();
        out.put("Alcance",q.getCoverageScope()==null?"Sin definir":q.getCoverageScope().description());
        out.put("Materiales",decimal(q.getMaterialCost()));out.put("Mano de obra",decimal(q.getLaborCost()));out.put("Equipo",decimal(q.getEquipmentCost()));
        out.put("Mano de obra global conservada",decimal(q.getLegacyLaborCost()));out.put("Indirectos",decimal(q.getIndirectCost()));out.put("Utilidad %",decimal(q.getProfitMargin()));
        out.put("Subtotal",decimal(q.getSubtotal()));out.put("Utilidad",decimal(q.getProfitAmount()));out.put("Total",decimal(q.getTotalCost()));out.put("Notas",q.getNotes());
        if(q.getCommercialPricing()!=null){
            var price=q.getCommercialPricing();
            out.put("Finanzas / costos directos",decimal(price.direct()));
            out.put("Finanzas / descuento",price.discount().mode()+" "+decimal(price.discount().entered())+" / "+decimal(price.discount().amount()));
            out.put("Finanzas / indirectos",price.indirect().mode()+" "+decimal(price.indirect().entered()));
            out.put("Finanzas / utilidad",price.profit().mode()+" "+decimal(price.profit().entered()));
            for(var tax:price.taxes()) out.put("Impuesto / "+tax.name(),decimal(tax.rate())+" % / "+decimal(tax.amount()));
            for(var line:price.materials())out.put("Suministro / "+line.location()+" / "+line.name()+" / "+line.key(),
                    line.supplier()+"; "+line.availability()+"; "+decimal(line.estimate()));
        }
        var structuralEstimate=q.getStructuralEstimate();
        if(structuralEstimate!=null){
            out.put("Presupuesto estructural preliminar", "#"+structuralEstimate.estimate().id()+" / "+structuralEstimate.status());
            out.put("Total preliminar de planeación",decimal(structuralEstimate.planningTotal()));
            // The archived snapshot is the authority, not the current floor plan or estimate.
            // Two allocations of equal value can change coverage without changing either total.
            var saved = structuralEstimate.estimate().snapshot();
            for(int i=0;i<saved.lines().size();i++){
                var line=saved.lines().get(i);
                boolean covered=structuralEstimate.excludedLines().contains(i);
                String disposition=covered?"Ya contemplada":i==1 && !structuralEstimate.excludedBeamAllocations().isEmpty()
                        ?"Parcial; ver espacios":"Adicional de planeación";
                out.put("Anteproyecto / "+line.label()+" / Alcance",disposition+"; "+(line.subtotal()==null?"Tarifa pendiente":decimal(line.subtotal())+" MXN"));
            }
            if("geometry-unit-rates-v1".equals(saved.rule()) && saved.lines().size()==2){
                for(int i=0;i<saved.beamAllocations().size();i++){
                    var row=saved.beamAllocations().get(i);
                    String identity=row.roomId()==null?"proyecto":"nivel #"+row.levelId()+", espacio #"+row.roomId();
                    boolean covered=structuralEstimate.excludedLines().contains(1)||structuralEstimate.excludedBeamAllocations().contains(i);
                    out.put("Anteproyecto / Trabe / "+row.location()+" ("+identity+")",
                            (covered?"Ya contemplada":"Adicional de planeación")+"; "+(row.amount()==null?"Tarifa pendiente":decimal(row.amount())+" MXN"));
                }
            }
        }
        out.put("Completitud",q.getCoverage()!=null&&q.getCoverage().complete()?"Completa en su alcance":"Preliminar");
        if(q.getCoverage()!=null){out.put("Pendientes generales",String.join("; ",q.getCoverage().pending()));for(var i:q.getCoverage().items())out.put("Elemento #"+i.elementId()+" / Alcance",i.status()+"; "+(i.reason()==null?"":i.reason())+"; "+String.join("; ",i.pending()));}
        if(q.getCoverageScope()!=null)for(var e:q.getCoverageScope().entries()) {
            String k="Elemento #"+e.elementId()+" / ";
            out.put(k+"Materiales declarados",String.valueOf(e.materialsRequired()));
            for(String type:List.of("Mano de obra adicional","Equipo adicional")) {
                var resource=type.startsWith("Mano")?e.labor():e.equipment();
                if(resource!=null){out.put(k+type+" requerido",String.valueOf(resource.required()));out.put(k+type+" cantidad",decimal(resource.quantity())+" "+resource.unit());out.put(k+type+" tarifa",decimal(resource.unitPrice()));}
            }
        }
        for(var m:s.materials()) {
            String k="Elemento #"+m.elementId()+" / Material #"+m.materialId()+" / ";
            out.put(k+"Cantidad base",decimal(m.quantity()));out.put(k+"Consumo por m²",decimal(m.performance()));
        }
        for(var entry:Map.of("project_name","Nombre del proyecto","client_name","Cliente","address","Dirección").entrySet()) if(s.project().get(entry.getKey())!=null)out.put("Proyecto / "+entry.getValue(),s.project().get(entry.getKey()).toString());
        out.put("Referencia estructural",s.structure()==null?"Sin revisión estructural":s.structure().number()+"; "+s.structure().review()+"; "+s.structure().execution()+"; desactualizada="+s.structure().stale());
        for(var room:q.getCoverageInventory())for(var e:room.elements()){
            String k="Elemento #"+e.id()+" / ";out.put(k+"Ubicación",room.levelName()+" / "+room.name());out.put(k+"Nombre",e.name());out.put(k+"Cantidad",decimal(e.quantity())+" "+e.unitMeasure());
            for(var m:e.materials()){
                String p=k+"Material #"+m.materialId()+" / ";out.put(p+"Nombre",m.name());out.put(p+"Cantidad",decimal(m.finalQuantity())+" "+m.unitMeasure());out.put(p+"Merma %",decimal(m.wastePercentage()));out.put(p+"Importe",decimal(m.calculatedCost()));out.put(p+"Tarifa",m.estimatedUnitPrice()==null?"Histórica desconocida; importe conservado":decimal(m.estimatedUnitPrice()));out.put(p+"Origen",m.quantityMode()+"; "+m.provenance());
            }
            if(e.recipe()!=null){var a=e.recipe();out.put(k+"Versión de receta",a.snapshot().definition().name()+" / #"+a.snapshot().versionId()+"; ajustada="+a.snapshot().adjusted());for(var l:a.snapshot().report().lines()){
                String p=k+l.work()+" / recurso "+l.resourceKey()+" / ";out.put(p+"Nombre",l.name());out.put(p+"Cantidad",decimal(l.quantity())+" "+l.unit());out.put(p+"Tarifa",decimal(l.price()));out.put(p+"Importe",decimal(l.cost()));out.put(p+"Procedencia",l.origin());
            }}
        }
        return out;
    }
    private List<Difference> diff(Snapshot before,Snapshot after){
        var a=flatten(before);var b=flatten(after);var keys=new TreeSet<>(a.keySet());keys.addAll(b.keySet());var result=new ArrayList<Difference>();
        for(String k:keys)if(!Objects.equals(a.get(k),b.get(k)))result.add(new Difference(k,a.get(k),b.get(k),!a.containsKey(k)?"Agregado":!b.containsKey(k)?"Eliminado":"Modificado"));return List.copyOf(result);
    }
    @Transactional(readOnly=true)
    public List<Difference> compare(Long id,long a,long b){return diff(get(id,a).snapshot(),get(id,b).snapshot());}
    private BigDecimal archivedBasis(MaterialInput m,Snapshot archived) {
        if(m.basisArea()!=null)return m.basisArea();
        if(!"AUTO".equals(m.mode()))return null;
        var area=archived.quotation().getCoverageInventory().stream().flatMap(r->r.elements().stream()).filter(e->e.id().equals(m.elementId())).findFirst().orElseThrow().quantity();
        return area!=null&&m.performance()!=null&&area.multiply(m.performance()).setScale(4,java.math.RoundingMode.HALF_UP).compareTo(m.quantity())==0?area:null;
    }
    private Snapshot proposed(Snapshot current,Snapshot archived) {
        var old=archived.quotation();var byId=new HashMap<Long,QuotationRoomDto.Element>();
        old.getCoverageInventory().forEach(r->r.elements().forEach(e->byId.put(e.id(),e)));
        Set<Long> available=new HashSet<>(sql.query("select id from materials",(r,n)->r.getLong(1)));
        var review=new ArrayList<String>();review.add("La base comercial requiere revisión explícita de sus partidas restauradas.");
        var rooms=new ArrayList<QuotationRoomDto>();var stored=new ArrayList<MaterialInput>();
        for(var room:current.quotation().getCoverageInventory()) {
            var entries=new ArrayList<QuotationRoomDto.Element>();BigDecimal roomCost=BigDecimal.ZERO;
            for(var live:room.elements()) {
                var original=byId.get(live.id());var next=live;
                if(original!=null) {
                    var lines=new ArrayList<QuotationRoomDto.MaterialLine>();BigDecimal cost=BigDecimal.ZERO;
                    for(var m:archived.materials())if(m.elementId().equals(live.id())) {
                        if(!available.contains(m.materialId())){review.add("Falta material #"+m.materialId()+" para el elemento #"+m.elementId()+".");continue;}
                        var label=original.materials().stream().filter(l->l.materialId().equals(m.materialId())).findFirst().orElseThrow();
                        lines.add(new QuotationRoomDto.MaterialLine(label.id(),m.materialId(),label.name(),label.unitMeasure(),m.quantity(),m.waste(),m.finalQuantity(),m.cost(),m.mode(),m.provenance(),m.overridePrice(),m.estimatedPrice(),archivedBasis(m,archived)));
                        stored.add(m);if(m.cost()!=null)cost=cost.add(m.cost());
                    }
                    var app=original.recipe();
                    if(app!=null){app=new RecipeModels.Application(live.id(),app.recipeId(),app.revision(),app.snapshot(),recipes.snapshotPending(live.id(),app.snapshot()));cost=cost.add(app.snapshot().report().materials());}
                    next=new QuotationRoomDto.Element(live.id(),live.name(),live.elementType(),live.quantity(),live.unitMeasure(),cost,List.copyOf(lines),app);
                } else for(var m:current.materials())if(m.elementId().equals(live.id()))stored.add(m);
                entries.add(next);roomCost=roomCost.add(next.materialCost());
            }
            rooms.add(new QuotationRoomDto(room.id(),room.name(),room.levelId(),room.levelName(),roomCost,List.copyOf(entries)));
        }
        var eval=QuotationCoverageEvaluator.evaluate(old.getCoverageScope(),rooms);var q=read(write(old),QuotationResponseDto.class);
        var material=eval.materialCost();var labor=eval.laborCost();var equipment=eval.equipmentCost();
        if(old.getCoverageScope()==null){material=rooms.stream().flatMap(r->r.elements().stream()).flatMap(e->e.materials().stream()).map(QuotationRoomDto.MaterialLine::calculatedCost).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);labor=old.getLegacyLaborCost()==null?old.getLaborCost():old.getLegacyLaborCost();equipment=BigDecimal.ZERO;}
        var subtotal=material.add(labor).add(equipment).add(old.getIndirectCost()).setScale(2,java.math.RoundingMode.HALF_UP);
        var profit=subtotal.multiply(old.getProfitMargin()).divide(new BigDecimal("100"),6,java.math.RoundingMode.HALF_UP).setScale(2,java.math.RoundingMode.HALF_UP);
        q.setMaterialCost(material);q.setLaborCost(labor);q.setEquipmentCost(equipment);q.setSubtotal(subtotal);q.setProfitAmount(profit);q.setTotalCost(subtotal.add(profit));
        q.setCoverageInventory(List.copyOf(rooms));q.setRooms(eval.pricedRooms());var pending=new ArrayList<>(eval.summary().pending());pending.addAll(review);q.setCoverage(new QuotationCoverage.Summary(false,List.copyOf(pending),eval.summary().items()));
        var commercial=restoredCommercial(current.quotation(),old,byId.keySet());
        if(commercial!=null)com.acdiorr.buildpilot.finance.CommercialPricing.present(q,commercial,
                com.acdiorr.buildpilot.finance.CommercialPricing.calculate(commercial,eval.pricedRooms(),labor,equipment));
        var activeEstimate=current.quotation().getStructuralEstimate();
        q.setStructuralEstimate(activeEstimate==null?null:activeEstimate.forRestoredScope());
        return new Snapshot(1,q,List.copyOf(stored),current.project(),current.structure());
    }
    private com.acdiorr.buildpilot.finance.CommercialPricing.Settings restoredCommercial(
            QuotationResponseDto live, QuotationResponseDto old, Set<Long> replaced) {
        var historical=old.getCommercialSettings();var present=live.getCommercialSettings();
        if(present==null)return historical;
        if(historical==null&&present.supplies().isEmpty())return null;
        var retained=new TreeMap<String,com.acdiorr.buildpilot.finance.CommercialPricing.Supply>();
        present.supplies().forEach((key,value)->{
            String[] parts=key.split(":",3);
            if(parts.length>=3&&!replaced.contains(Long.valueOf(parts[1])))retained.put(key,value);
        });
        if(historical==null&&retained.isEmpty())return null;
        var base=historical==null?com.acdiorr.buildpilot.finance.CommercialPricing.legacy(old.getIndirectCost(),old.getProfitMargin()):historical;
        retained.putAll(base.supplies());
        return new com.acdiorr.buildpilot.finance.CommercialPricing.Settings(base.indirect(),base.profit(),base.discount(),base.taxes(),retained);
    }
    public RestorePreview restorePreview(Long id,long number){
        lock(id);var version=get(id,number);var current=capture(id);
        return new RestorePreview(hash(List.of(version.id(),current)),diff(current,proposed(current,version.snapshot())),List.of(
            "Se restauran alcance, entradas financieras y partidas de los elementos de esa versión que aún existen.",
            "El presupuesto estructural vinculado se conserva y queda pendiente de confirmar frente al alcance restaurado.",
            "La geometría y la estructura actuales se conservan. Los elementos nuevos permanecen y requieren clasificar su alcance.",
            "Las cantidades, fuentes eliminadas y materiales no disponibles se señalan como pendientes. Revisa antes de emitir otra versión.",
            "Las aplicaciones, materiales y ajustes actuales de esos elementos se reemplazan por los de la versión elegida; la versión guardada permanece intacta."));
    }
    public QuotationResponseDto restore(Long id,long number,Restore request){
        lock(id);identified();var p=restorePreview(id,number);if(!p.token().equals(request.token()))throw invalid("El borrador cambió; vuelve a revisar las diferencias antes de restaurar.");
        var before=capture(id);var v=get(id,number);var s=v.snapshot();var old=s.quotation();var current=quotations.findLockedByProjectId(id).orElseThrow();
        Set<Long> existing=sql.query("select e.id from construction_elements e left join rooms r on r.id=e.room_id left join project_levels l on l.id=e.exterior_level_id where coalesce(r.project_id,l.project_id)=?",(r,n)->r.getLong(1),id).stream().collect(java.util.stream.Collectors.toSet());
        var targets=old.getCoverageInventory().stream().flatMap(r->r.elements().stream()).filter(e->existing.contains(e.id())).toList();var targetIds=targets.stream().map(QuotationRoomDto.Element::id).collect(java.util.stream.Collectors.toSet());
        var sources=new HashSet<Long>();for(var e:targets)if(e.recipe()!=null)e.recipe().snapshot().report().bases().forEach(b->sources.add(b.elementId()));
        var otherApps=sql.query("select element_id,snapshot::text from work_recipe_applications a join construction_elements e on e.id=a.element_id left join rooms r on r.id=e.room_id left join project_levels l on l.id=e.exterior_level_id where coalesce(r.project_id,l.project_id)=?",(r,n)->Map.entry(r.getLong(1),read(r.getString(2),RecipeModels.Snapshot.class)),id);
        for(var a:otherApps)if(!targetIds.contains(a.getKey())&&a.getValue().report().bases().stream().anyMatch(b->sources.contains(b.elementId())))throw invalid("Una aplicación nueva utiliza un componente de la versión anterior. Resuelve ese vínculo antes de restaurar para evitar doble cobro.");
        var warnings=new ArrayList<String>();warnings.add("Base comercial v"+number+": revisa y confirma las partidas restauradas. Motivo: "+request.reason().trim());
        em.flush();
        for(var e:targets){
            sql.update("delete from element_materials where construction_element_id=?",e.id());
            if(e.recipe()==null)sql.update("delete from work_recipe_applications where element_id=?",e.id());
            else{
                var a=e.recipe();
                sql.update("insert into work_recipe_applications(element_id,recipe_id,version_id,revision,snapshot) values(?,?,?,1,?::jsonb) on conflict(element_id) do update set recipe_id=excluded.recipe_id,version_id=excluded.version_id,revision=work_recipe_applications.revision+1,snapshot=excluded.snapshot,updated_at=now()",e.id(),a.recipeId(),a.snapshot().versionId(),write(a.snapshot()));
            }
        }
        for(var m:s.materials())if(targetIds.contains(m.elementId())){
            if(Boolean.FALSE.equals(sql.queryForObject("select exists(select 1 from materials where id=?)",Boolean.class,m.materialId()))){warnings.add("Falta material #"+m.materialId()+" para el elemento #"+m.elementId()+"; restituye el suministro o excluye explícitamente ese trabajo.");continue;}
            BigDecimal basis=archivedBasis(m,s);
            if(basis==null&&"AUTO".equals(m.mode()))warnings.add("Verifica el área de cálculo del material #"+m.materialId()+" en el elemento #"+m.elementId()+"; reestima o declara captura manual con procedencia.");
            sql.update("insert into element_materials(construction_element_id,material_id,required_quantity,performance_per_m2,waste_percentage,final_quantity,calculated_cost,notes,quantity_mode,quantity_provenance,unit_price_override,estimated_unit_price,basis_area,created_at) values(?,?,?,?,?,?,?,?,?,?,?,?,?,now())",m.elementId(),m.materialId(),m.quantity(),m.performance(),m.waste(),m.finalQuantity(),m.cost(),m.notes(),m.mode(),m.provenance(),m.overridePrice(),m.estimatedPrice(),basis);
        }
        Long quoteId=current.getId();
        current.setLaborCost(old.getLegacyLaborCost()==null?old.getLaborCost():old.getLegacyLaborCost());current.setIndirectCost(old.getIndirectCost());current.setProfitMargin(old.getProfitMargin());current.setCoverageScope(old.getCoverageScope());current.setNotes(old.getNotes());current.setBasisVersionId(v.id());current.setBasisWarnings(warnings);
        var historicIds=old.getCoverageInventory().stream().flatMap(r->r.elements().stream()).map(QuotationRoomDto.Element::id).collect(java.util.stream.Collectors.toSet());
        current.setCommercialSettings(restoredCommercial(before.quotation(),old,historicIds));
        sql.update("update quotation_structural_estimates set reviewed_basis=null where quotation_id=?",quoteId);
        quotations.saveAndFlush(current);em.clear();return quotes.getById(quoteId);
    }
    public QuotationResponseDto resolve(Long id,Restore r){
        lock(id);identified();var p=preview(id);if(!p.token().equals(r.token()))throw invalid("El borrador cambió; revisa nuevamente sus pendientes.");
        var q=quotations.findLockedByProjectId(id).orElseThrow();
        if(q.getBasisVersionId()==null||q.getBasisWarnings().isEmpty())throw invalid("No hay una revisión pendiente de base comercial.");
        for(String w:q.getBasisWarnings()){
            var m=java.util.regex.Pattern.compile("Falta material #(\\d+) para el elemento #(\\d+)").matcher(w);
            if(m.find()){
                Long material=Long.valueOf(m.group(1)),element=Long.valueOf(m.group(2));
                boolean excluded=q.getCoverageScope()!=null&&q.getCoverageScope().entries().stream().anyMatch(e->e.elementId().equals(element)&&e.disposition()!=QuotationCoverage.Disposition.INCLUDED);
                if(!excluded&&!materials.existsByConstructionElementIdAndMaterialId(element,material))throw invalid("Resuelve el material faltante o excluye explícitamente su trabajo antes de cerrar la revisión.");
            }
            var area=java.util.regex.Pattern.compile("Verifica el área de cálculo del material #(\\d+) en el elemento #(\\d+)").matcher(w);
            if(area.find()) {
                Long material=Long.valueOf(area.group(1)),element=Long.valueOf(area.group(2));
                boolean excluded=q.getCoverageScope()!=null&&q.getCoverageScope().entries().stream().anyMatch(e->e.elementId().equals(element)&&e.disposition()!=QuotationCoverage.Disposition.INCLUDED);
                var line=materials.findByConstructionElementId(element).stream().filter(l->l.getMaterial().getId().equals(material)).findFirst();
                if(!excluded&&(line.isEmpty()||!line.get().isManualQuantity()&&line.get().getBasisArea()==null))throw invalid("Reestima la cantidad automática sin fuente verificable, declárala manual con procedencia o excluye el trabajo.");
            }
        }
        q.setBasisWarnings(new ArrayList<>());q.setNotes((q.getNotes()==null?"":q.getNotes()+"\n")+"Revisión de base comercial: "+r.reason().trim());quotations.saveAndFlush(q);return quotes.getById(q.getId());
    }
}
