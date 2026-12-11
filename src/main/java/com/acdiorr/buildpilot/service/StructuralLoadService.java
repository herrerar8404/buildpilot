package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.StructuralLoadRequest.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.Provenance;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.type.TypeReference;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** Inventory of declared external loads. This service neither builds nor solves an analytical model. */
@Service @RequiredArgsConstructor
public class StructuralLoadService {
 private final StructuralRevisionService structure;
 private final ProjectRepository projects;
 private final StructuralLoadPackageRepository packages;
 private final ObjectMapper json;
 public record PhysicalTarget(Target target,Long id,BigDecimal measure,String unit) {}
 public record Resultant(String id,Map<Direction,BigDecimal> components,String unit) {}
 public record Summary(List<PhysicalTarget> targets,List<Resultant> cases,List<Resultant> combinations,List<String> pending) {}
 public record Response(Long id,Long revisionNumber,Long structuralRevisionId,String structuralSnapshotHash,String snapshotHash,
  String ownerIdentity,Instant createdAt,boolean stale,String executionState,String verificationState,String reviewState,StructuralLoadRequest input,Summary summary) {}
 @Transactional(readOnly=true)
 public List<PhysicalTarget> targets(Long projectId,Long revisionId){return targets(structure.get(projectId,revisionId).architecture());}
 @Transactional(readOnly=true)
 public List<Response> list(Long projectId,Long revisionId){var revision=structure.get(projectId,revisionId);var all=packages.findByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId);return all.stream().map(p->response(p,revision,all.get(0).getId())).toList();}
 Optional<Response> latest(StructuralRevisionResponse revision){
  return packages.findFirstByStructuralRevisionIdOrderByRevisionNumberDesc(revision.id())
   .map(p -> response(p,revision,p.getId()));
 }
 @Transactional
 public Response create(Long projectId,Long revisionId,StructuralLoadRequest request){
  projects.findLockedById(projectId).orElseThrow(()->new ProjectNotFoundException(projectId));
  var revision=structure.get(projectId,revisionId);
  if(revision.stale())throw invalid("La captura estructural está desactualizada; guarda una versión nueva antes de registrar cargas.");
  var all=packages.findByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId);long last=all.isEmpty()?0:all.get(0).getRevisionNumber();
  if(request.expectedRevision()==null || request.expectedRevision()!=last)throw invalid("El registro de cargas cambió; recarga antes de guardar.");
  var summary=summarize(request,revision);
  String input=structure.canonical(request),output=structure.canonical(summary);
  var saved=packages.saveAndFlush(StructuralLoadPackage.builder().structuralRevision(structure.find(projectId,revisionId)).revisionNumber(last+1)
   .ownerIdentity(request.ownerIdentity().trim()).inputJson(input).summaryJson(output)
   .snapshotHash(StructuralRevisionService.hash(revision.snapshotHash()+":load-inventory-1:"+input+":"+output)).createdAt(Instant.now()).build());
  return response(saved,revision,saved.getId());
 }
 private Response response(StructuralLoadPackage p,StructuralRevisionResponse revision,Long latest){return new Response(p.getId(),p.getRevisionNumber(),revision.id(),revision.snapshotHash(),p.getSnapshotHash(),p.getOwnerIdentity(),p.getCreatedAt(),revision.stale() || !p.getId().equals(latest),"NOT_RUN","NOT_CHECKED","UNREVIEWED",json.readValue(p.getInputJson(),StructuralLoadRequest.class),json.readValue(p.getSummaryJson(),Summary.class));}
 private Summary summarize(StructuralLoadRequest input,StructuralRevisionResponse revision){
  var targets=targets(revision.architecture());
  Set<String> sources=new HashSet<>();revision.input().sources().forEach(s->sources.add(s.id()));
  Map<String,Map<Direction,BigDecimal>> sums=new LinkedHashMap<>();Set<String> loaded=new HashSet<>();
  for(var c:input.cases()){if(sums.putIfAbsent(c.id(),new EnumMap<>(Direction.class))!=null)throw invalid("Caso de carga repetido: "+c.id());source(sources,c.sourceId());}
  Set<String> loadIds=new HashSet<>();
  for(var load:input.loads()){
   if(!loadIds.add(load.id()))throw invalid("Carga repetida: "+load.id());
   var vector=sums.get(load.caseId());if(vector==null)throw invalid("La carga referencia un caso inexistente.");
   source(sources,load.sourceId());
   if(load.provenance()==Provenance.PRELIMINARY_ASSUMPTION && (load.assumptionReason()==null || load.assumptionReason().isBlank()))throw invalid("Explica el supuesto preliminar de la carga.");
   BigDecimal measure;String unit;
   if(load.target()==Target.PROJECT){if(load.targetId()!=null)throw invalid("Una carga de proyecto no referencia un cuerpo físico.");measure=BigDecimal.ONE;unit="kN";}
   else {var target=targets.stream().filter(t->t.target()==load.target() && t.id().equals(load.targetId())).findFirst().orElseThrow(()->invalid("Cuerpo físico ajeno a la instantánea."));measure=target.measure();unit=load.target()==Target.WALL?"kN/m":"kN/m2";}
   if(!unit.equals(load.unit()))throw invalid("Unidad incompatible para el destino; usa "+unit+".");
   if(measure==null || measure.signum()<=0)throw invalid("Falta geometría medible del cuerpo; no se reemplaza por cero.");
   vector.merge(load.direction(),load.value().multiply(measure),BigDecimal::add);loaded.add(load.caseId());
  }
  Set<String> combinationIds=new HashSet<>();List<Resultant> combinations=new ArrayList<>();
  for(var combination:input.combinations()){
   if(!combinationIds.add(combination.id()))throw invalid("Combinación repetida.");source(sources,combination.sourceId());
   var vector=new EnumMap<Direction,BigDecimal>(Direction.class);Set<String> used=new HashSet<>();
   for(var term:combination.terms()){
    var c=sums.get(term.caseId());if(c==null || !loaded.contains(term.caseId()))throw invalid("La combinación usa un caso inexistente o sin cargas declaradas.");
    if(!used.add(term.caseId()) || term.factor().signum()==0)throw invalid("Término repetido o factor cero; omítelo explícitamente.");
    c.forEach((direction,value)->vector.merge(direction,value.multiply(term.factor()),BigDecimal::add));
   }combinations.add(new Resultant(combination.id(),Map.copyOf(vector),"kN"));
  }
  List<String> pending=new ArrayList<>();
  if(input.cases().isEmpty())pending.add("Faltan casos de carga declarados.");
  for(var c:input.cases())if(!loaded.contains(c.id()))pending.add("Caso sin cargas declaradas: "+c.id());
  if(input.combinations().isEmpty())pending.add("Faltan combinaciones con fuente; no se generan factores normativos.");
  if(input.loads().stream().anyMatch(l->l.provenance()==Provenance.PRELIMINARY_ASSUMPTION))pending.add("Hay cargas basadas en supuestos preliminares.");
  pending.add("Inventario parcial declarado: no prueba cobertura de peso propio, ocupación, viento o sismo. Las cargas no registradas son desconocidas.");
  pending.add("Falta modelo analítico validado: nodos, posiciones de aplicación, apoyos, conexiones, diafragmas y cimentación. Las resultantes son sumas de fuerzas declaradas, sin momentos, reparto, reacciones ni esfuerzos.");
  pending.add("Faltan perfil normativo, capacidades y referencias independientes revisadas de BP-010. No se ejecutó un solucionador ni se comprobó estabilidad.");
  return new Summary(targets,sums.entrySet().stream().map(e->new Resultant(e.getKey(),Map.copyOf(e.getValue()),"kN")).toList(),List.copyOf(combinations),List.copyOf(pending));
 }
 @SuppressWarnings("unchecked")
 private List<PhysicalTarget> targets(Map<String,Object> architecture){
  Map<Long,PhysicalTarget> walls=new TreeMap<>();
  for(var room:(List<Map<String,Object>>)architecture.getOrDefault("rooms",List.of()))
   for(var wall:(List<Map<String,Object>>)room.getOrDefault("walls",List.of())){
    long id=((Number)wall.get("id")).longValue();walls.putIfAbsent(id,new PhysicalTarget(Target.WALL,id,decimal(wall.get("length")),"m"));
   }
  List<PhysicalTarget> result=new ArrayList<>(walls.values());
  for(var surface:(List<Map<String,Object>>)architecture.getOrDefault("surfaces",List.of()))result.add(new PhysicalTarget(Target.SURFACE,((Number)surface.get("id")).longValue(),decimal(surface.get("netArea")),"m2"));
  return List.copyOf(result);
 }
 private BigDecimal decimal(Object n){return n==null?null:new BigDecimal(n.toString());}
 private void source(Set<String> sources,String id){if(!sources.contains(id))throw invalid("Fuente no registrada en la captura estructural: "+id);}
 private StructuralConflictException invalid(String message){return new StructuralConflictException(message);}
}
