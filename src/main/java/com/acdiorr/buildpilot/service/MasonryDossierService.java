package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.MasonryDossierRequest.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.*;

/** Captures the confinement system without substituting frame-column rules or asserting adequacy. */
@Service @RequiredArgsConstructor
public class MasonryDossierService {
 private final StructuralRevisionService structure;
 private final StructuralLoadService loads;
 private final ProjectRepository projects;
 private final StructuralLoadPackageRepository loadPackages;
 private final MasonryDossierRepository dossiers;
 private final ObjectMapper json;
 public record Wall(Long id,Long levelId,String structuralRole,int openings) {}
 public record PanelStatus(Long wallId,List<String> missingCapture) {}
 public record Report(List<Wall> walls,List<PanelStatus> panels,List<String> pending) {}
 public record Response(Long id,Long revisionNumber,Long structuralRevisionId,Long loadPackageId,String structuralSnapshotHash,String snapshotHash,
  String ownerIdentity,Instant createdAt,boolean stale,String executionState,String verificationState,String reviewState,MasonryDossierRequest input,Report report) {}
 @Transactional(readOnly=true) public List<Wall> walls(Long projectId,Long revisionId){return walls(structure.get(projectId,revisionId).architecture());}
 @Transactional(readOnly=true) public List<Response> list(Long projectId,Long revisionId){var revision=structure.get(projectId,revisionId);var loadHistory=loads.list(projectId,revisionId);Long latestLoad=loadHistory.isEmpty()?null:loadHistory.get(0).id();var all=dossiers.findByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId);return all.stream().map(d->response(d,revision,all.get(0).getId(),latestLoad)).toList();}
 @Transactional public Response create(Long projectId,Long revisionId,MasonryDossierRequest input){
  projects.findLockedById(projectId).orElseThrow(()->new ProjectNotFoundException(projectId));
  var revision=structure.get(projectId,revisionId);
  if(revision.stale())throw invalid("Captura estructural desactualizada; guarda una nueva versión.");
  if(revision.input().system()==SystemType.RC1)throw invalid("El expediente de mampostería requiere CM1 o la parte de mampostería de MX1.");
  var loadHistory=loads.list(projectId,revisionId);Long latestLoad=loadHistory.isEmpty()?null:loadHistory.get(0).id();
  if(!Objects.equals(latestLoad,input.expectedLoadPackageId()))throw invalid("Cambió el inventario de cargas; recarga antes de guardar el expediente.");
  var history=dossiers.findByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId);long last=history.isEmpty()?0:history.get(0).getRevisionNumber();
  if(input.expectedRevision()==null || input.expectedRevision()!=last)throw invalid("Cambió el expediente; recarga antes de guardar.");
  var report=report(input,revision,latestLoad);String data=structure.canonical(input),output=structure.canonical(report);
  String loadHash=loadHistory.isEmpty()?"unknown":loadHistory.get(0).snapshotHash();
  var d=dossiers.saveAndFlush(MasonryDossier.builder().structuralRevision(structure.find(projectId,revisionId)).loadPackage(latestLoad==null?null:loadPackages.getReferenceById(latestLoad))
   .revisionNumber(last+1).ownerIdentity(input.ownerIdentity().trim()).inputJson(data).reportJson(output)
   .snapshotHash(StructuralRevisionService.hash(revision.snapshotHash()+":"+loadHash+":masonry-capture-1:"+data+":"+output)).createdAt(Instant.now()).build());
  return response(d,revision,d.getId(),latestLoad);
 }
 private Response response(MasonryDossier d,StructuralRevisionResponse revision,Long latest,Long latestLoad){Long loadId=d.getLoadPackage()==null?null:d.getLoadPackage().getId();return new Response(d.getId(),d.getRevisionNumber(),revision.id(),loadId,revision.snapshotHash(),d.getSnapshotHash(),d.getOwnerIdentity(),d.getCreatedAt(),revision.stale() || !d.getId().equals(latest) || !Objects.equals(loadId,latestLoad),"NOT_RUN","NOT_CHECKED","UNREVIEWED",json.readValue(d.getInputJson(),MasonryDossierRequest.class),json.readValue(d.getReportJson(),Report.class));}
 private Report report(MasonryDossierRequest input,StructuralRevisionResponse revision,Long loadId){
  var walls=walls(revision.architecture());Set<Long> ids=new HashSet<>();walls.forEach(w->ids.add(w.id()));Set<String> sources=new HashSet<>();revision.input().sources().forEach(s->sources.add(s.id()));
  Map<Long,Panel> panels=new HashMap<>();
  for(var panel:input.panels()){
   if(!ids.contains(panel.wallId()))throw invalid("El muro no pertenece a esta instantánea.");
   if(panels.putIfAbsent(panel.wallId(),panel)!=null)throw invalid("Un muro físico compartido tiene un solo expediente; evita duplicarlo por habitación.");
   provenance(sources,panel.sourceId(),panel.provenance(),panel.assumptionReason());
  }
  Set<String> confinementIds=new HashSet<>();
  for(var c:input.confinement()){
   if(!confinementIds.add(c.physicalId().trim()))throw invalid("Identificador de confinamiento repetido; vincula el mismo cuerpo a sus muros.");
   Set<Long> used=new HashSet<>();for(Long wallId:c.wallIds())if(!panels.containsKey(wallId) || !used.add(wallId))throw invalid("El confinamiento debe vincular muros capturados sin repetirlos.");
   provenance(sources,c.sourceId(),c.provenance(),c.assumptionReason());
   validateAxis(c);
  }
  List<PanelStatus> statuses=new ArrayList<>();
  for(var wall:walls){var panel=panels.get(wall.id());List<String> missing=new ArrayList<>();
   if(panel==null)missing.add("Sin captura del sistema de este muro; no se presume que sea mampostería estructural.");
   else {
    if(blank(panel.pieceSpecification()))missing.add("Especificación de pieza pendiente.");if(blank(panel.mortarSpecification()))missing.add("Especificación de mortero pendiente.");if(blank(panel.assemblyReference()))missing.add("Referencia del ensamblaje/ensayo pendiente.");
    if(blank(panel.slabConnection()))missing.add("Detalle de conexión con losa pendiente.");if(blank(panel.foundationConnection()))missing.add("Detalle de conexión con cimentación pendiente.");
    if(!"LOAD_BEARING_PROPOSED".equals(wall.structuralRole()))missing.add("Función portante del muro sin proponer en el plano.");
    for(Kind kind:Kind.values())if(input.confinement().stream().noneMatch(c->c.kind()==kind && c.wallIds().contains(wall.id())))missing.add("Sin captura de "+kind+"; no es una comprobación de disposición o suficiencia.");
    if(wall.openings()>0)missing.add("Las aberturas requieren modelado y detalle de bordes/dinteles según el método pendiente.");
   }statuses.add(new PanelStatus(wall.id(),List.copyOf(missing)));
  }
  List<String> pending=new ArrayList<>();
  if(input.panels().isEmpty())pending.add("Sin muros de mampostería declarados.");
  for(var c:input.confinement()){
   if(c.length()==null || c.sectionWidth()==null || c.sectionDepth()==null)pending.add("Geometría de confinamiento incompleta: "+c.physicalId());
   if(c.axis()==null)pending.add("Ubicación del eje pendiente: "+c.physicalId());
   if(blank(c.detailReference()))pending.add("Detalle de armado, anclaje y conexiones pendiente: "+c.physicalId());
  }
  if(input.panels().stream().anyMatch(p->p.provenance()==Provenance.PRELIMINARY_ASSUMPTION) || input.confinement().stream().anyMatch(c->c.provenance()==Provenance.PRELIMINARY_ASSUMPTION))pending.add("El expediente contiene supuestos preliminares.");
  if(loadId==null)pending.add("No hay inventario de cargas vinculado.");
  pending.add("Falta análisis global ejecutado y validado de BP-012; un inventario de cargas no contiene demandas de diseño.");
  pending.add("Faltan perfil normativo, método CM1 y referencias independientes con revisión especializada. No se dimensionó ni comprobó capacidad, separación, esbeltez, confinamiento, refuerzo o cimentación.");
  pending.add("No hay despiece ni cantidades de obra: falta verificar geometría, intersecciones y detalles; no se altera presupuesto ni se duplican cuerpos de muro.");
  if(revision.input().system()==SystemType.MX1)pending.add("La interfaz con marcos y compatibilidad del sistema mixto requieren BP-014/BP-015; este expediente no valida MX1.");
  return new Report(walls,List.copyOf(statuses),List.copyOf(pending));
 }
 private void validateAxis(Confinement member) {
  if(member.axis()==null)return;
  Point start=member.axis().start(),end=member.axis().end();
  if(!complete(start) || !complete(end))throw invalid("Captura las coordenadas X, Y y Z en ambos extremos del eje.");
  if(start.x().compareTo(end.x())==0 && start.y().compareTo(end.y())==0 && start.z().compareTo(end.z())==0){
   throw invalid("El inicio y el fin del eje deben ser distintos: "+member.physicalId());
  }
 }
 private boolean complete(Point point){return point!=null && point.x()!=null && point.y()!=null && point.z()!=null;}
 private void provenance(Set<String> sources,String source,Provenance provenance,String reason){if(!sources.contains(source))throw invalid("Fuente ajena a la captura estructural.");if(provenance==Provenance.PRELIMINARY_ASSUMPTION && blank(reason))throw invalid("Explica el supuesto preliminar.");}
 private boolean blank(String value){return value==null || value.isBlank();}
 @SuppressWarnings("unchecked") private List<Wall> walls(Map<String,Object> architecture){Map<Long,Wall> result=new TreeMap<>();for(var room:(List<Map<String,Object>>)architecture.getOrDefault("rooms",List.of()))for(var wall:(List<Map<String,Object>>)room.getOrDefault("walls",List.of())){long id=((Number)wall.get("id")).longValue();result.putIfAbsent(id,new Wall(id,((Number)room.get("levelId")).longValue(),String.valueOf(wall.get("structuralRole")),((List<?>)wall.getOrDefault("openings",List.of())).size()));}return List.copyOf(result.values());}
 private StructuralConflictException invalid(String message){return new StructuralConflictException(message);}
}
