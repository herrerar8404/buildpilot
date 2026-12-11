package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.MasonryDossierRequest.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.ProjectStatus;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest
class MasonryDossierIntegrationTest {
 @Autowired MasonryDossierService masonry;@Autowired StructuralRevisionService structure;@Autowired StructuralLoadService loads;
 @Autowired ProjectService projects;@Autowired RoomService rooms;@Autowired PhysicalWallService walls;@Autowired JdbcTemplate sql;
 Long project,room,wall,revision;
 BigDecimal d(String s){return new BigDecimal(s);}
 @BeforeEach void setup(){project=projects.createProject(ProjectRequestDto.builder().projectName("BP013").clientName("Test").status(ProjectStatus.PENDING).landWidth(d("20")).landLength(d("20")).build()).getId();room=rooms.createRoom(project,room("0")).getId();wall=walls.create(room,new PhysicalWallRequestDto("Muro",2,d("0"),d("4"),d("3"),d(".15"),PhysicalWall.StructuralRole.LOAD_BEARING_PROPOSED,List.of())).wall().id();revision=capture(SystemType.CM1);}
 Long capture(SystemType system){return structure.create(project,new StructuralRevisionRequest((long)structure.list(project).size(),"Local",system,1,"Casa","Sitio",null,null,List.of(new Source("s","Documento","Local","1",null)),List.of())).id();}
 RoomRequestDto room(String x){return RoomRequestDto.builder().name("A").width(d("4")).length(d("4")).height(d("3")).positionX(d(x)).positionY(d("0")).build();}
 Panel panel(Long id){return new Panel(id,"Pieza ensayada","Mortero especificado","Ensayo del ensamblaje",null,null,"s",Provenance.SPECIFIED,null);}
 Confinement member(String id,Kind kind,Long... wallIds){return member(id,kind,null,wallIds);}
 Confinement member(String id,Kind kind,Axis axis,Long... wallIds){
  return new Confinement(id,kind,List.of(wallIds),null,null,null,null,"s",Provenance.SPECIFIED,null,axis);
 }
 MasonryDossierRequest input(long expected,Long load,List<Panel> panels,List<Confinement> members){return new MasonryDossierRequest(expected,load,"Local",panels,members);}
 @AfterEach void cleanup(){projects.deleteProject(project);}
 @Test void unknownDimensionsAndDetailsRemainPendingWithoutInventedDesign(){var r=masonry.create(project,revision,input(0,null,List.of(panel(wall)),List.of(member("C1",Kind.CASTILLO,wall))));assertNull(r.input().confinement().get(0).length());assertNull(r.input().confinement().get(0).sectionWidth());assertEquals("NOT_RUN",r.executionState());assertEquals("NOT_CHECKED",r.verificationState());assertEquals("UNREVIEWED",r.reviewState());assertTrue(r.report().pending().stream().anyMatch(s->s.contains("Geometría de confinamiento incompleta")));assertTrue(r.report().panels().get(0).missingCapture().stream().anyMatch(s->s.contains("Sin captura de CADENA")));assertTrue(r.report().pending().stream().anyMatch(s->s.contains("No hay despiece")));}
 @Test void sharedWallHasOnePanelAndCannotBeCapturedTwice(){Long second=rooms.createRoom(project,room("4")).getId();walls.share(room,wall,new ShareWallRequestDto(second,d("0"),d("4"),4,d("0")));revision=capture(SystemType.CM1);assertEquals(1,masonry.walls(project,revision).size());assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(0,null,List.of(panel(wall),panel(wall)),List.of())));}
 @Test void oneConfinementBodyCanLinkTwoWallsWithoutDuplicatingIdentity(){var other=walls.create(room,new PhysicalWallRequestDto("Otro",1,d("0"),d("4"),d("3"),d(".15"),PhysicalWall.StructuralRole.LOAD_BEARING_PROPOSED,List.of())).wall().id();revision=capture(SystemType.CM1);var r=masonry.create(project,revision,input(0,null,List.of(panel(wall),panel(other)),List.of(member("C1",Kind.CASTILLO,wall,other))));assertEquals(1,r.input().confinement().size());assertEquals(2,r.input().confinement().get(0).wallIds().size());assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(1,null,List.of(panel(wall),panel(other)),List.of(member("C1",Kind.CASTILLO,wall),member("C1",Kind.CASTILLO,other)))));}
 @Test void rejectsForeignWallsSourcesReferencesAndUnexplainedAssumptions(){assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(0,null,List.of(panel(Long.MAX_VALUE)),List.of())));assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(0,null,List.of(),List.of(member("C1",Kind.CASTILLO,wall)))));var p=panel(wall);var bad=new Panel(wall,p.pieceSpecification(),p.mortarSpecification(),null,null,null,"foreign",Provenance.SPECIFIED,null);assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(0,null,List.of(bad),List.of())));var assumption=new Panel(wall,null,null,null,null,null,"s",Provenance.PRELIMINARY_ASSUMPTION,null);assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(0,null,List.of(assumption),List.of())));}
 @Test void rejectsFrameOnlySystemAndKeepsMixedSystemPending(){revision=capture(SystemType.RC1);assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(0,null,List.of(),List.of())));revision=capture(SystemType.MX1);var r=masonry.create(project,revision,input(0,null,List.of(),List.of()));assertTrue(r.report().pending().stream().anyMatch(s->s.contains("no valida MX1")));}
 @Test void changedLoadInventoryInvalidatesDossierAndRejectsOutdatedLoadReference(){var old=masonry.create(project,revision,input(0,null,List.of(),List.of()));var a=loads.create(project,revision,new StructuralLoadRequest(0L,"Local",List.of(),List.of(),List.of()));assertTrue(masonry.list(project,revision).get(0).stale());assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(1,null,List.of(),List.of())));var current=masonry.create(project,revision,input(1,a.id(),List.of(),List.of()));assertFalse(current.stale());loads.create(project,revision,new StructuralLoadRequest(1L,"Local",List.of(),List.of(),List.of()));assertTrue(masonry.list(project,revision).get(0).stale());assertEquals(old.snapshotHash(),masonry.list(project,revision).get(1).snapshotHash());}
 @Test void preservesImmutableHistoryAndChecksExpectedRevision(){var r=masonry.create(project,revision,input(0,null,List.of(),List.of()));assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(0,null,List.of(),List.of())));masonry.create(project,revision,input(1,null,List.of(panel(wall)),List.of()));var history=masonry.list(project,revision);assertTrue(history.get(1).stale());assertFalse(history.get(0).stale());assertThrows(org.springframework.dao.DataAccessException.class,()->sql.update("update masonry_dossiers set owner_identity='fake' where id=?",r.id()));assertEquals(r.snapshotHash(),masonry.list(project,revision).get(1).snapshotHash());}
 @Test void preservesDeclaredCoordinatesAndReadsRecordsWithoutAnAxis(){
  var prior=masonry.create(project,revision,input(0,null,List.of(panel(wall)),List.of(member("C1",Kind.CASTILLO,wall))));
  Axis axis=new Axis(new Point(d("4"),d("0"),d("-0.2")),new Point(d("4"),d("0"),d("3")));
  var next=masonry.create(project,revision,input(1,null,List.of(panel(wall)),List.of(member("C1",Kind.CASTILLO,axis,wall))));

  var history=masonry.list(project,revision);
  assertEquals(axis,history.get(0).input().confinement().get(0).axis());
  assertNull(history.get(0).input().confinement().get(0).length());
  assertEquals("NOT_CHECKED",next.verificationState());
  assertTrue(next.report().pending().stream().noneMatch(message->message.contains("Ubicación del eje pendiente")));
  assertEquals(prior.snapshotHash(),history.get(1).snapshotHash());
  assertNull(history.get(1).input().confinement().get(0).axis());
  assertTrue(history.get(1).report().pending().contains("Ubicación del eje pendiente: C1"));
  assertFalse(sql.queryForObject("select input_json from masonry_dossiers where id=?",String.class,prior.id()).contains("\"axis\""));
 }

 @Test void rejectsIncompleteOrCoincidentAxesWithoutCreatingARevision(){
  Point start=new Point(d("0"),d("0"),d("0"));
  Axis incomplete=new Axis(start,new Point(d("0"),null,d("3")));
  Axis coincident=new Axis(start,new Point(d("0.00"),d("0.0"),d("0")));
  for(var axis:List.of(incomplete,coincident)){
   assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,
    input(0,null,List.of(panel(wall)),List.of(member("C1",Kind.CASTILLO,axis,wall)))));
  }
  assertTrue(masonry.list(project,revision).isEmpty());
 }
 @Test void architecturalChangeInvalidatesAndCannotBeBypassedByRestoringGeometry(){var r=masonry.create(project,revision,input(0,null,List.of(panel(wall)),List.of()));rooms.updateRoom(room,room("2"));rooms.updateRoom(room,room("0"));assertTrue(masonry.list(project,revision).get(0).stale());assertThrows(StructuralConflictException.class,()->masonry.create(project,revision,input(1,null,List.of(),List.of())));assertEquals(r.snapshotHash(),masonry.list(project,revision).get(0).snapshotHash());}
}
