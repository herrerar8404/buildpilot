package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.type.TypeReference;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

@Service @RequiredArgsConstructor
public class StructuralRevisionService {
 private final ProjectRepository projects;
 private final StructuralRevisionRepository revisions;
 private final FloorPlanService floorPlan;
 private final ObjectMapper json;
 private final NormativeCatalogService normative;
 public record Field(String key,String label,String unit,boolean positive,List<SystemType> systems) {}
 private static final List<SystemType> ALL=List.of(SystemType.values());
 private static final List<SystemType> MASONRY=List.of(SystemType.CM1,SystemType.MX1);
 private static final List<Field> FIELDS=List.of(
  new Field("concrete.E","Módulo elástico del concreto","kN/m2",true,ALL),
  new Field("concrete.fc","Resistencia especificada del concreto","kN/m2",true,ALL),
  new Field("concrete.unitWeight","Peso volumétrico del concreto","kN/m3",true,ALL),
  new Field("rebar.fy","Fluencia del acero de refuerzo","kN/m2",true,ALL),
  new Field("rebar.Es","Módulo elástico del acero de refuerzo","kN/m2",true,ALL),
  new Field("masonry.fm","Resistencia de la mampostería","kN/m2",true,MASONRY),
  new Field("masonry.Em","Módulo elástico de la mampostería","kN/m2",true,MASONRY),
  new Field("masonry.Gm","Módulo de cortante de la mampostería","kN/m2",true,MASONRY),
  new Field("masonry.unitWeight","Peso volumétrico de la mampostería","kN/m3",true,MASONRY),
  new Field("soil.bearingPressure","Capacidad/presión del informe geotécnico","kN/m2",true,ALL),
  new Field("soil.subgradeModulus","Módulo de balasto con definición del informe","kN/m3",true,ALL),
  new Field("loads.dead","Carga permanente adicional declarada","kN/m2",false,ALL),
  new Field("loads.live","Carga variable declarada","kN/m2",false,ALL));
 public List<Field> fields(){return FIELDS;}
 private Project project(Long id){return projects.findById(id).orElseThrow(()->new ProjectNotFoundException(id));}
 @Transactional(readOnly=true)
 public List<StructuralRevisionResponse> list(Long id){var p=project(id);var all=revisions.findByProjectIdOrderByRevisionNumberDesc(id);var current=all.isEmpty()?null:architecture(id);return all.stream().map(r->response(r,p,all.get(0).getId(),current)).toList();}
 @Transactional(readOnly=true)
 public StructuralRevisionResponse get(Long projectId,Long id){var p=project(projectId);var r=find(projectId,id);var latest=revisions.findFirstByProjectIdOrderByRevisionNumberDesc(projectId).orElseThrow();return response(r,p,latest.getId(),architecture(projectId));}
 @Transactional
 public StructuralRevisionResponse create(Long projectId,StructuralRevisionRequest request){
  var p=projects.findLockedById(projectId).orElseThrow(()->new ProjectNotFoundException(projectId));
  var latest=revisions.findFirstByProjectIdOrderByRevisionNumberDesc(projectId);
  long last=latest.map(StructuralRevision::getRevisionNumber).orElse(0L);
  if(request.expectedRevision()==null || request.expectedRevision()!=last)throw new StructuralConflictException("La versión cambió. Recarga los datos antes de guardar; no se sobrescribe otra captura.");
  var plan=floorPlan.getFloorPlan(projectId);
  Map<String,Object> arch=architecture(plan);validate(request,arch);
  Map<String,Object> context=new TreeMap<>();context.put("candidateEngine",Map.of("name","OpenSeesPy","packageVersion","3.8.0.0","state","CANDIDATE_NOT_EXECUTED"));context.put("projectNormativeContext",normative.snapshot(projectId));context.put("normativeProfile",normative.context(projectId).current().profile());context.put("methodRevision",null);context.put("approvedCapabilities",List.of());
  var roomNames=new TreeMap<String,String>();
  plan.getRooms().forEach(room->{if(room.getName()!=null && !room.getName().isBlank())roomNames.put(room.getId().toString(),room.getName());});
  var levelNames=new TreeMap<String,String>();
  plan.getLevels().forEach(level->{if(level.name()!=null && !level.name().isBlank())levelNames.put(level.id().toString(),level.name());});
  context.put("planLabels",Map.of("rooms",roomNames,"levels",levelNames));
  String inputs=canonical(request),geometry=canonical(arch),contextJson=canonical(context),ih=hash(inputs),ah=hash(geometry);
  var saved=revisions.saveAndFlush(StructuralRevision.builder().project(p).revisionNumber(last+1).architectureEpoch(p.getStructuralEpoch()).schemaVersion(1)
   .ownerIdentity(request.ownerIdentity().trim()).inputJson(inputs).architectureJson(geometry).contextJson(contextJson).inputHash(ih).architectureHash(ah)
   .snapshotHash(hash(ih+":"+ah+":"+p.getStructuralEpoch()+":schema-1:"+hash(contextJson))).createdAt(Instant.now()).build());
  return response(saved,p,saved.getId(),arch);
 }
 public StructuralRevision find(Long projectId,Long id){return revisions.findByIdAndProjectId(id,projectId).orElseThrow(()->new StructuralConflictException("La versión estructural no pertenece al proyecto."));}
 public Map<String,Object> architecture(Long projectId){
  return architecture(floorPlan.getFloorPlan(projectId));
 }
 private Map<String,Object> architecture(FloorPlanResponseDto plan){
  Map<String,Object> data=json.convertValue(plan,new TypeReference<Map<String,Object>>(){});
  data.remove("validation");data.remove("selectedLevelId");data.remove("projectName");
  return removePresentation(data);
 }
 @SuppressWarnings("unchecked") private Map<String,Object> removePresentation(Map<String,Object> data){
  Map<String,Object> result=new TreeMap<>();
  for(var entry:data.entrySet()){
   String key=entry.getKey();if(key.equals("components") || key.equals("name") || key.endsWith("Name"))continue;
   Object value=entry.getValue();
   if(value instanceof Map<?,?> map)value=removePresentation((Map<String,Object>)map);
   else if(value instanceof List<?> list)value=list.stream().map(v->v instanceof Map<?,?> map?removePresentation((Map<String,Object>)map):v).toList();
   result.put(key,value);
  }return result;
 }
 private void validate(StructuralRevisionRequest request,Map<String,Object> arch){
  Set<String> sources=new HashSet<>();for(var source:request.sources())if(!sources.add(source.id()))throw invalid("El ID de fuente está repetido: "+source.id());
  Set<String> values=new HashSet<>();
  for(var m:request.measurements()){
   var field=FIELDS.stream().filter(f->f.key().equals(m.key()) && f.systems().contains(request.system())).findFirst().orElseThrow(()->invalid("Propiedad no admitida para el sistema: "+m.key()));
   if(!field.unit().equals(m.unit()))throw invalid("Unidad incompatible para "+field.label()+"; usa "+field.unit()+". No se convierten unidades silenciosamente.");
   if(m.value()==null || m.value().signum()<0 || (field.positive() && m.value().signum()==0))throw invalid("Valor fuera de rango para "+field.label()+".");
   if(!sources.contains(m.sourceId()))throw invalid("La propiedad "+field.label()+" referencia una fuente inexistente.");
   if(m.provenance()==Provenance.PRELIMINARY_ASSUMPTION && (m.assumptionReason()==null || m.assumptionReason().isBlank()))throw invalid("Explica el supuesto preliminar de "+field.label()+".");
   if(!values.add(m.key()+":"+m.subject()+":"+m.subjectId()))throw invalid("La propiedad está repetida para el mismo elemento: "+field.label());
   if(m.subject()==Subject.PROJECT){if(m.subjectId()!=null)throw invalid("La propiedad de proyecto no necesita ID de elemento.");}
   else {
    String collection=switch(m.subject()){case ROOM->"rooms";case SURFACE->"surfaces";case WALL->"walls";default->throw invalid("Destino inválido");};
    if(m.subjectId()==null || !containsId(arch,collection,m.subjectId()))throw invalid("El elemento de la propiedad no pertenece al proyecto: "+m.subject()+" #"+m.subjectId());
   }
  }
 }
 @SuppressWarnings("unchecked") private boolean containsId(Map<String,Object> data,String collection,Long id){
  for(var entry:data.entrySet()){
   if(entry.getKey().equals(collection) && entry.getValue() instanceof List<?> list && list.stream().anyMatch(v->v instanceof Map<?,?> map && map.get("id") instanceof Number n && n.longValue()==id))return true;
   if(entry.getValue() instanceof List<?> list)for(Object v:list)if(v instanceof Map<?,?> map && containsId((Map<String,Object>)map,collection,id))return true;
  }return false;
 }
 private StructuralRevisionResponse response(StructuralRevision r,Project p,Long latestId,Map<String,Object> current){
  var input=json.readValue(r.getInputJson(),StructuralRevisionRequest.class);
  var arch=json.readValue(r.getArchitectureJson(),new TypeReference<Map<String,Object>>(){});
  boolean stale=!r.getId().equals(latestId) || !r.getArchitectureEpoch().equals(p.getStructuralEpoch()) || (current!=null && !r.getArchitectureHash().equals(hash(canonical(current))));
  var savedContext=json.readValue(r.getContextJson(),new TypeReference<Map<String,Object>>(){});
  boolean structuredJurisdiction=savedContext.get("projectNormativeContext") instanceof Map<?,?> ctx
   && ctx.get("location") instanceof Map<?,?> location
   && location.get("municipality") instanceof String municipality && !municipality.isBlank();
  List<String> pending=new ArrayList<>();
  if((input.jurisdiction()==null || input.jurisdiction().isBlank()) && !structuredJurisdiction)pending.add("Falta declarar la jurisdicción de esta captura; consulta ubicación/perfil del proyecto.");
  pending.addAll(normative.eligibility(p.getId(),input.system(),input.declaredLevels(),input.occupancy()).reasons());
  pending.add("No existe un perfil normativo ni método de cálculo aprobado para esta versión; la captura no habilita cálculo validado.");
  if(stale)pending.add("Versión desactualizada: conserva el historial y guarda una nueva captura antes de ejecutar.");
  if(arch.get("levels") instanceof List<?> list && list.size()!=input.declaredLevels())pending.add("Los niveles declarados no coinciden con las plantas del plano.");
  for(var f:FIELDS)if(f.systems().contains(input.system()) && input.measurements().stream().noneMatch(m->m.key().equals(f.key())))pending.add("Dato pendiente de método/alcance: "+f.label()+".");
  if(input.sources().stream().anyMatch(s->s.sha256()==null))pending.add("Hay fuentes sin huella documental: su referencia se conserva, sin presentarlas como verificadas.");
  return new StructuralRevisionResponse(r.getId(),r.getRevisionNumber(),r.getSchemaVersion(),r.getOwnerIdentity(),r.getCreatedAt(),r.getArchitectureEpoch(),p.getStructuralEpoch(),r.getInputHash(),r.getArchitectureHash(),r.getSnapshotHash(),stale,
   input.measurements().stream().anyMatch(m->m.provenance()==Provenance.PRELIMINARY_ASSUMPTION)?"PRELIMINARY_PROPOSAL":"ARCHITECTURAL_DRAFT","NOT_RUN","NOT_CHECKED","UNREVIEWED",input,arch,savedContext,List.copyOf(pending));
 }
 private StructuralConflictException invalid(String message){return new StructuralConflictException(message);}
 public String canonical(Object value){return json.writeValueAsString(sort(json.convertValue(value,Object.class)));}
 private Object sort(Object value){
  if(value instanceof Map<?,?> map){Map<String,Object> sorted=new TreeMap<>();map.forEach((k,v)->sorted.put(k.toString(),sort(v)));return sorted;}
  if(value instanceof List<?> list)return list.stream().map(this::sort).toList();
  if(value instanceof Number number)return new BigDecimal(number.toString()).stripTrailingZeros();return value;
 }
 public static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
