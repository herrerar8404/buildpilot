package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.StructuralLoadRequest.*;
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
class StructuralLoadIntegrationTest {
 @Autowired StructuralLoadService loads; @Autowired StructuralRevisionService structure; @Autowired ProjectService projects; @Autowired RoomService rooms;
 @Autowired StructuralPreparationService preparation; @Autowired ProjectLevelService levels;
 @Autowired PhysicalWallService walls; @Autowired HorizontalSurfaceService surfaces; @Autowired JdbcTemplate sql;
 Long project,room,revision,wall,surface;
 BigDecimal d(String v){return new BigDecimal(v);}
 @BeforeEach void setup(){
  project=projects.createProject(ProjectRequestDto.builder().projectName("BP012").clientName("Test").status(ProjectStatus.PENDING).landWidth(d("20")).landLength(d("20")).build()).getId();
  room=rooms.createRoom(project,room("0")).getId();
  wall=walls.create(room,new PhysicalWallRequestDto("Muro",2,d("0"),d("4"),d("3"),d(".15"),PhysicalWall.StructuralRole.UNDETERMINED,List.of())).wall().id();
  surface=surfaces.create(project,new HorizontalSurfaceRequestDto("Piso",HorizontalSurface.Kind.FLOOR,d("0"),d("0"),d("4"),d("4"),d("0"),d(".1"),List.of(new HorizontalSurfaceRequestDto.Hole(null,"Hueco",d("1"),d("1"),d("1"),d("1"))),List.of(new HorizontalSurfaceRequestDto.Attachment(null,room,HorizontalSurface.Component.TOP,d("0"),d("0"),d("4"),d("4"))))).id();
  revision=capture();
 }
 Long capture(){return capture(1);}
 Long capture(int levelCount){return structure.create(project,new StructuralRevisionRequest((long)structure.list(project).size(),"Local",SystemType.CM1,levelCount,"Casa","Sitio",null,null,List.of(new Source("s","Documento","Local","1",null)),List.of())).id();}
 RoomRequestDto room(String x){return RoomRequestDto.builder().name("A").width(d("4")).length(d("4")).height(d("3")).positionX(d(x)).positionY(d("0")).build();}
 @AfterEach void cleanup(){projects.deleteProject(project);}
 Load load(String id,String caseId,Target target,Long targetId,String value,String unit){return new Load(id,caseId,target,targetId,Direction.Z,d(value),unit,"s",Provenance.SPECIFIED,null);}
 StructuralLoadRequest input(long expected,List<Load> values,List<Combination> combinations){return new StructuralLoadRequest(expected,"Local",List.of(new LoadCase("D","Permanente",Kind.DEAD,"s"),new LoadCase("L","Variable",Kind.LIVE,"s")),values,combinations);}
 @Test void summarizesOnlyDeclaredLoadsUsingNetAreaAndExplicitCombinationFactors(){var p=loads.create(project,revision,input(0,List.of(load("a","D",Target.WALL,wall,"-2","kN/m"),load("b","D",Target.SURFACE,surface,"-3","kN/m2"),load("c","L",Target.PROJECT,null,"-5","kN")),List.of(new Combination("U","Declarada","s",List.of(new Term("D",d("1.2")),new Term("L",d("1.6")))))));assertEquals(0,d("-53").compareTo(p.summary().cases().get(0).components().get(Direction.Z)));assertEquals(0,d("-71.6").compareTo(p.summary().combinations().get(0).components().get(Direction.Z)));assertEquals("NOT_RUN",p.executionState());assertEquals("UNREVIEWED",p.reviewState());assertFalse(p.stale());assertTrue(p.summary().pending().stream().anyMatch(s->s.contains("ni se comprobó estabilidad")));}
 @Test void missingCasesStayUnknownInsteadOfBecomingZero(){var p=loads.create(project,revision,input(0,List.of(),List.of()));assertTrue(p.summary().cases().get(0).components().isEmpty());assertTrue(p.summary().pending().stream().anyMatch(s->s.contains("Caso sin cargas")));assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(1,List.of(),List.of(new Combination("U","X","s",List.of(new Term("D",d("1"))))))));}
 @Test void rejectsForeignTargetsWrongUnitsMissingSourcesAndInvalidReferences(){
  assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(load("a","D",Target.WALL,Long.MAX_VALUE,"1","kN/m")),List.of())));
  assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(load("a","D",Target.WALL,wall,"1","MPa")),List.of())));
  assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(load("a","foreign",Target.PROJECT,null,"1","kN")),List.of())));
  var v=load("a","D",Target.PROJECT,null,"1","kN");var missing=new Load(v.id(),v.caseId(),v.target(),v.targetId(),v.direction(),v.value(),v.unit(),"absent",v.provenance(),null);
  assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(missing),List.of())));
 }
 @Test void requiresAssumptionReasonAndUniqueLoadAndCombinationTerms(){var v=load("a","D",Target.PROJECT,null,"1","kN");var assumption=new Load(v.id(),v.caseId(),v.target(),v.targetId(),v.direction(),v.value(),v.unit(),v.sourceId(),Provenance.PRELIMINARY_ASSUMPTION,null);assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(assumption),List.of())));assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(v,v),List.of())));assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(v),List.of(new Combination("U","X","s",List.of(new Term("D",d("1")),new Term("D",d("2"))))))));}
 @Test void keepsImmutablePackagesRejectsLostUpdatesAndInvalidatesOnGeometryChange(){var a=loads.create(project,revision,input(0,List.of(load("a","D",Target.PROJECT,null,"-7","kN")),List.of()));assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(0,List.of(),List.of())));var b=loads.create(project,revision,input(1,List.of(),List.of()));var list=loads.list(project,revision);assertEquals(2,list.size());assertTrue(list.get(1).stale());assertFalse(list.get(0).stale());assertEquals(a.snapshotHash(),list.get(1).snapshotHash());assertThrows(org.springframework.dao.DataAccessException.class,()->sql.update("update structural_load_packages set owner_identity='fake' where id=?",a.id()));var updated=room("0");updated.setHeight(d("3.1"));rooms.updateRoom(room,updated);assertTrue(loads.list(project,revision).get(0).stale());assertThrows(StructuralConflictException.class,()->loads.create(project,revision,input(2,List.of(),List.of())));assertEquals(b.snapshotHash(),loads.list(project,revision).get(0).snapshotHash());}
 @Test void sharedWallAppearsOnlyOnceAcrossRooms(){var second=rooms.createRoom(project,room("4")).getId();walls.share(room,wall,new ShareWallRequestDto(second,d("0"),d("4"),4,d("0")));revision=capture();assertEquals(1,loads.targets(project,revision).stream().filter(t->t.target()==Target.WALL).count());}

 @Test void preparationKeepsOnePhysicalWallAndOneInterfloorSurfaceWithBothFaces() {
  Long lower = levels.list(project).get(0).id();
  Long adjacent = rooms.createRoom(project, room("4")).getId();
  walls.share(room, wall, new ShareWallRequestDto(adjacent, d("0"), d("4"), 4, d("0")));
  Long upper = levels.create(project, new ProjectLevelRequestDto("Alta", d("3.2"), d("3"))).id();
  var upperRoom = room("0");
  upperRoom.setLevelId(upper);
  Long upperRoomId = rooms.createRoom(project, upperRoom).getId();
  Long slab = surfaces.create(project, new HorizontalSurfaceRequestDto("Entrepiso", HorizontalSurface.Kind.INTERFLOOR,
    d("0"), d("0"), d("4"), d("4"), d("3.2"), d(".2"), List.of(), List.of(
     new HorizontalSurfaceRequestDto.Attachment(null, room, HorizontalSurface.Component.BOTTOM, d("0"), d("0"), d("4"), d("4")),
     new HorizontalSurfaceRequestDto.Attachment(null, upperRoomId, HorizontalSurface.Component.TOP, d("0"), d("0"), d("4"), d("4"))))).id();
  revision = capture(2);

  var report = preparation.inspect(project, revision);
  assertEquals(List.of(lower, upper), report.levels().stream().map(StructuralPreparationService.Level::id).toList());
  assertEquals(2, report.levels().get(0).roomCount());
  assertEquals(List.of(wall), report.levels().get(0).wallIds());
  assertTrue(report.levels().get(1).wallIds().isEmpty());
  assertEquals(2, report.surfaces().size());
  var interfloor = report.surfaces().stream().filter(s -> s.id().equals(slab)).findFirst().orElseThrow();
  assertEquals(List.of(new StructuralPreparationService.Face(lower, HorizontalSurface.Component.BOTTOM),
                       new StructuralPreparationService.Face(upper, HorizontalSurface.Component.TOP)), interfloor.faces());
  assertNull(report.loads());
  assertFalse(report.stale());
  assertEquals("NOT_RUN", report.executionState());
 }

 @Test void preparationUsesLatestLoadsAndKeepsHistoricGeometryAfterChanges() {
  loads.create(project, revision, input(0, List.of(), List.of()));
  var latest = loads.create(project, revision, input(1,
    List.of(load("zero", "D", Target.PROJECT, null, "0", "kN")), List.of()));
  var report = preparation.inspect(project, revision);
  assertEquals(latest.snapshotHash(), report.loads().snapshotHash());
  assertEquals(1, report.loads().loadCount());
  assertEquals(List.of("L"), report.loads().emptyCaseIds());
  assertEquals(0, report.loads().combinationCount());

  Long upper = levels.create(project, new ProjectLevelRequestDto("Alta", d("3.2"), d("3"))).id();
  var historical = preparation.inspect(project, revision);
  assertTrue(historical.stale());
  assertEquals(report.levels(), historical.levels());
  assertEquals(latest.snapshotHash(), historical.loads().snapshotHash());

  var current = preparation.inspect(project, capture());
  assertFalse(current.stale());
  assertNull(current.loads());
  assertTrue(current.pending().stream().anyMatch(p -> p.contains("no coinciden")));
  assertTrue(current.pending().stream().anyMatch(p -> p.contains("#" + upper + " está capturada sin habitaciones")));
 }
}
