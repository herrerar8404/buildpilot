package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest @AutoConfigureMockMvc
class StructuralRevisionIntegrationTest {
 @Autowired StructuralRevisionService structure;@Autowired ProjectService projects;@Autowired RoomService rooms;
 @Autowired ProjectLevelService levels;@Autowired PhysicalWallService walls;@Autowired HorizontalSurfaceService surfaces;
 @Autowired MaterialRepository materials;@Autowired ElementMaterialService lines;@Autowired JdbcTemplate sql;@Autowired MockMvc mvc;
 Long project,room,material;
 BigDecimal d(String s){return new BigDecimal(s);}
 @BeforeEach void setup(){project=projects.createProject(ProjectRequestDto.builder().projectName("BP011").clientName("Test").status(ProjectStatus.PENDING).landWidth(d("20")).landLength(d("20")).build()).getId();room=rooms.createRoom(project,room("0")).getId();}
 @AfterEach void cleanup(){projects.deleteProject(project);if(material!=null)materials.deleteById(material);}
 RoomRequestDto room(String x){return RoomRequestDto.builder().name("A").width(d("4")).length(d("4")).height(d("3")).positionX(d(x)).positionY(d("0")).build();}
 StructuralRevisionRequest request(long expected,Measurement... values){return new StructuralRevisionRequest(expected,"Ricardo (declaración local)",SystemType.CM1,1,"Vivienda","Sitio por medir",null,"Sin apoyos dentro de cochera",List.of(new Source("doc-1","Informe de prueba","Documento local de prueba","R1",null)),List.of(values));}
 Measurement value(String key,String unit,String v,Provenance source,String reason){return new Measurement(key,Subject.PROJECT,null,d(v),unit,source,"doc-1",reason);}
 PhysicalWallRequestDto wall(){return new PhysicalWallRequestDto("Muro",1,d("0"),d("4"),d("3"),d(".15"),PhysicalWall.StructuralRole.UNDETERMINED,List.of());}
 @Test void emptyDraftPreservesUnknownPropertiesAndHasNoCalculationOrApproval(){var r=structure.create(project,request(0));assertTrue(r.input().measurements().isEmpty());assertEquals("ARCHITECTURAL_DRAFT",r.stage());assertEquals("NOT_RUN",r.executionState());assertEquals("UNREVIEWED",r.reviewState());assertFalse(r.stale());assertTrue(r.pending().stream().anyMatch(p->p.contains("jurisdicción")));assertTrue(r.architecture().containsKey("rooms"));assertEquals(64,r.snapshotHash().length());}
 @Test void measurementsKeepExactValueUnitsSourceAndExplicitAssumptions(){var v=value("concrete.E","kN/m2","123456789012.12345678",Provenance.PRELIMINARY_ASSUMPTION,"Solo sensibilidad preliminar");var saved=structure.create(project,request(0,v));var got=structure.get(project,saved.id());assertEquals(0,v.value().compareTo(got.input().measurements().get(0).value()));assertEquals("PRELIMINARY_PROPOSAL",got.stage());assertEquals("doc-1",got.input().measurements().get(0).sourceId());}
 @Test void rejectsMissingSourcesWrongUnitsInvalidValuesAndUnexplainedAssumptions(){
  assertThrows(StructuralConflictException.class,()->structure.create(project,request(0,value("concrete.E","MPa","25000",Provenance.SPECIFIED,null))));
  assertThrows(StructuralConflictException.class,()->structure.create(project,request(0,value("concrete.E","kN/m2","0",Provenance.SPECIFIED,null))));
  assertThrows(StructuralConflictException.class,()->structure.create(project,request(0,value("concrete.E","kN/m2","25000",Provenance.PRELIMINARY_ASSUMPTION,null))));
  var v=new Measurement("concrete.E",Subject.PROJECT,null,d("25000"),"kN/m2",Provenance.MEASURED,"foreign",null);assertThrows(StructuralConflictException.class,()->structure.create(project,request(0,v)));assertTrue(structure.list(project).isEmpty());
 }
 @Test void rejectsDuplicatePropertiesAndReferencesToAnotherProjectsElements(){var v=value("concrete.E","kN/m2","25000",Provenance.SPECIFIED,null);assertThrows(StructuralConflictException.class,()->structure.create(project,request(0,v,v)));var foreign=new Measurement(v.key(),Subject.ROOM,Long.MAX_VALUE,v.value(),v.unit(),v.provenance(),v.sourceId(),null);assertThrows(StructuralConflictException.class,()->structure.create(project,request(0,foreign)));}
 @Test void versionsAreImmutableAndOldVersionsStayStaleEvenWhenInputsAreRestored(){var a=structure.create(project,request(0));var b=structure.create(project,request(1,value("concrete.E","kN/m2","25000000",Provenance.SPECIFIED,null)));var c=structure.create(project,request(2));assertTrue(structure.get(project,a.id()).stale());assertTrue(structure.get(project,b.id()).stale());assertFalse(structure.get(project,c.id()).stale());assertEquals(a.architectureHash(),c.architectureHash());assertTrue(structure.get(project,a.id()).input().measurements().isEmpty());assertThrows(org.springframework.dao.DataAccessException.class,()->sql.update("update structural_revisions set owner_identity='fake' where id=?",a.id()));}
 @Test void rejectsLostUpdatesAndKeepsAllRevisions(){structure.create(project,request(0));assertThrows(StructuralConflictException.class,()->structure.create(project,request(0)));assertEquals(1,structure.list(project).size());}
 @Test void architecturalChangesInvalidateWithoutRewritingTheSnapshotAndRevertingDoesNotReviveIt(){var a=structure.create(project,request(0));rooms.updateRoom(room,room("2"));assertTrue(structure.get(project,a.id()).stale());rooms.updateRoom(room,room("0"));var got=structure.get(project,a.id());assertTrue(got.stale());assertEquals(a.architectureHash(),got.architectureHash());assertEquals(a.architecture(),got.architecture());assertTrue(got.currentArchitectureEpoch()>got.architectureEpoch());}
 @Test void rejectedGeometryDoesNotInvalidateTheSnapshot(){var a=structure.create(project,request(0));assertThrows(PlanValidationException.class,()->rooms.updateRoom(room,room("19")));assertFalse(structure.get(project,a.id()).stale());}
 @Test void wallOpeningAndSurfaceGeometryChangesInvalidateTheArchitecture(){var a=structure.create(project,request(0));var w=walls.create(room,wall());assertTrue(structure.get(project,a.id()).stale());var b=structure.create(project,request(1));var opening=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d("1"),d("0"),d("1"),d("1"));var v=wall();walls.update(room,w.wall().id(),new PhysicalWallRequestDto(v.name(),v.sideNumber(),v.offset(),v.length(),v.height(),v.thickness(),v.structuralRole(),List.of(opening)));assertTrue(structure.get(project,b.id()).stale());var c=structure.create(project,request(2));surfaces.create(project,new HorizontalSurfaceRequestDto("Piso",HorizontalSurface.Kind.FLOOR,d("0"),d("0"),d("4"),d("4"),d("0"),d(".1"),List.of(),List.of(new HorizontalSurfaceRequestDto.Attachment(null,room,HorizontalSurface.Component.TOP,d("0"),d("0"),d("4"),d("4")))));assertTrue(structure.get(project,c.id()).stale());}
 @Test void priceAndMaterialAssignmentsDoNotChangeStructuralInputs(){var w=walls.create(room,wall());var a=structure.create(project,request(0));material=materials.save(Material.builder().name("Price fixture "+project).materialType(MaterialType.OTHER).unitMeasure(UnitMeasure.UNIT).unitPrice(d("10")).build()).getId();lines.createElementMaterial(w.components().get(0).getId(),material,ElementMaterialRequestDto.builder().requiredQuantity(d("1")).performancePerM2(d("1")).wastePercentage(d("0")).build());walls.reestimate(room);assertFalse(structure.get(project,a.id()).stale());}
 @Test void levelChangesInvalidateTheArchitecture(){var a=structure.create(project,request(0));levels.create(project,new ProjectLevelRequestDto("Alta",d("3.2"),d("3")));assertTrue(structure.get(project,a.id()).stale());assertTrue(structure.create(project,request(1)).pending().stream().anyMatch(p->p.contains("niveles declarados")));}
 @Test void simultaneousVersionCreatesCannotLoseAnUpdate() throws Exception {var executor=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);try{Callable<Boolean> save=()->{start.await();try{structure.create(project,request(0));return true;}catch(StructuralConflictException e){return false;}};var a=executor.submit(save);var b=executor.submit(save);start.countDown();assertNotEquals(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));assertEquals(1,structure.list(project).size());}finally{executor.shutdownNow();}}
 @Test void httpContractKeepsDraftsUnreviewedAndRejectsMutationEndpoints() throws Exception {
  mvc.perform(post("/api/v1/projects/"+project+"/structural-revisions").contentType("application/json").content("{\"expectedRevision\":0,\"ownerIdentity\":\"Propietario local\",\"system\":\"CM1\",\"declaredLevels\":1,\"occupancy\":\"Casa\",\"location\":\"Pendiente\",\"sources\":[],\"measurements\":[],\"reviewState\":\"REVIEWED\",\"executionState\":\"COMPLETED\"}"))
   .andExpect(status().isCreated()).andExpect(jsonPath("$.reviewState").value("UNREVIEWED")).andExpect(jsonPath("$.executionState").value("NOT_RUN"));
  var id=structure.list(project).get(0).id();mvc.perform(put("/api/v1/projects/"+project+"/structural-revisions/"+id).contentType("application/json").content("{}" )).andExpect(status().isMethodNotAllowed());
 }
}
