package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.PlanValidationDto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.*;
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
class PlanValidationIntegrationTest {
    @Autowired ProjectService projects;@Autowired RoomService rooms;@Autowired ProjectLevelService levels;
    @Autowired PlanValidationService validation;@Autowired PhysicalWallService walls;@Autowired HorizontalSurfaceService surfaces;
    @Autowired FloorPlanService plans;@Autowired MockMvc mvc;@Autowired JdbcTemplate sql;
    Long project;
    BigDecimal d(String s){return new BigDecimal(s).setScale(2);}
    PlanVertex p(String x,String y){return new PlanVertex(d(x),d(y));}
    List<PlanVertex> box(String x,String y,String w,String l){return PlanGeometry.rectangle(new SurfaceRect(d(x),d(y),d(w),d(l)));}
    ProjectRequestDto projectRequest(String width,String length){return ProjectRequestDto.builder().projectName("BP009").clientName("Test").status(ProjectStatus.PENDING).landWidth(width==null?null:d(width)).landLength(length==null?null:d(length)).build();}
    RoomRequestDto room(String name,String x,String y){return RoomRequestDto.builder().name(name).shapeType(RoomShapeType.RECTANGLE).width(d("2")).length(d("2")).height(d("3")).positionX(d(x)).positionY(d(y)).build();}
    Long add(String name,String x,String y){return rooms.createRoom(project,room(name,x,y)).getId();}
    boolean has(PlanValidationDto report,String code){return report.issues().stream().anyMatch(i -> i.code().equals(code));}
    PhysicalWallRequestDto wall(PhysicalWallRequestDto.Opening... openings){return new PhysicalWallRequestDto("Muro",1,d("0"),d("2"),d("3"),d(".15"),PhysicalWall.StructuralRole.UNDETERMINED,List.of(openings));}
    PhysicalWallRequestDto.Opening opening(Long id,String y){return new PhysicalWallRequestDto.Opening(id,RoomOpening.OpeningType.WINDOW,d(".25"),d(y),d("1"),d("1"));}
    @BeforeEach void setup(){project=projects.createProject(projectRequest("20","20")).getId();}
    @AfterEach void cleanup(){projects.deleteProject(project);}

    @Test void rejectsSameLevelInteriorOverlapOnCreateAndMoveAndPreservesStoredRoom() {
        Long a=add("A","0","0"),b=add("B","3","0");
        var error=assertThrows(PlanValidationException.class,()->add("C","1","1"));assertTrue(has(error.getValidation(),"ROOM_OVERLAP"));assertTrue(error.getMessage().contains("A"));
        assertThrows(PlanValidationException.class,()->rooms.updateRoom(b,room("B","1","0")));
        assertEquals(d("3"),rooms.findById(b).getPositionX());assertEquals(2,rooms.findAllByProject(project).size());assertEquals(Status.VALID,validation.inspect(project).status());assertNotNull(a);
    }
    @Test void exactSharedEdgesAndPointContactAreAllowedButEvenSmallInteriorOverlapIsRejected() {
        add("A","0","0");add("B","2","0");add("C","4","2");
        assertEquals(Status.VALID,validation.inspect(project).status());
        assertThrows(PlanValidationException.class,()->add("D","1.99","1.99"));
    }
    @Test void identicalCoordinatesOnDifferentLevelsAreValidAndAnIncompatibleLevelMoveRollsBack() {
        add("Baja","0","0");var upper=levels.create(project,new ProjectLevelRequestDto("Alta",d("3.2"),d("3")));
        var req=room("Alta","0","0");req.setLevelId(upper.id());Long id=rooms.createRoom(project,req).getId();
        assertEquals(Status.VALID,validation.inspect(project).status());
        req.setLevelId(levels.list(project).get(0).id());assertThrows(PlanValidationException.class,()->rooms.updateRoom(id,req));assertEquals(upper.id(),rooms.findById(id).getLevelId());
    }
    @Test void actualLContourAllowsItsEmptyCornerAndRejectsAnInteriorIntersection() {
        var req=room("L","0","0");req.setShapeType(RoomShapeType.IRREGULAR);req.setContour(PolygonGeometryTest.l());rooms.createRoom(project,req);
        Long b=add("Esquina libre","2","2");assertEquals(Status.VALID,validation.inspect(project).status());
        assertThrows(PlanValidationException.class,()->rooms.updateRoom(b,room("Invasión","1.99","2")));
    }
    @Test void complementaryDiagonalTrianglesCanShareAnEdge() {
        var req=room("Triángulo A","0","0");req.setShapeType(RoomShapeType.IRREGULAR);req.setContour(List.of(p("0","0"),p("3","0"),p("0","4")));rooms.createRoom(project,req);
        req=room("Triángulo B","0","0");req.setShapeType(RoomShapeType.IRREGULAR);req.setContour(List.of(p("3","0"),p("3","4"),p("0","4")));rooms.createRoom(project,req);
        assertEquals(Status.VALID,validation.inspect(project).status());assertFalse(has(validation.inspect(project),"DISCONNECTED_SPACES"));
    }
    @Test void roomAtTheLandBoundaryFitsAndExceedingByOneCentimetreDoesNot() {
        Long id=add("Borde","18","18");assertThrows(PlanValidationException.class,()->rooms.updateRoom(id,room("Fuera","18.01","18")));
        assertEquals(d("18"),rooms.findById(id).getPositionX());assertEquals(d("20"),projects.findById(project).getLandWidth());
    }
    @Test void shrinkingLandRollsBackAndAnExplicitBoundaryMustFitItToo() {
        add("Borde","18","0");assertThrows(PlanValidationException.class,()->projects.updateProject(project,projectRequest("19.99","20")));assertEquals(d("20"),projects.findById(project).getLandWidth());
        validation.updateBoundary(project,new BuildableBoundaryRequest(box("0","0","20","20")));
        assertThrows(PlanValidationException.class,()->projects.updateProject(project,projectRequest("20","19.99")));assertEquals(d("20"),projects.findById(project).getLandLength());
    }
    @Test void explicitConcaveBuildableBoundaryIsRespectedWithoutInferringSetbacks() {
        add("Borde sin retiro","0","0");validation.updateBoundary(project,new BuildableBoundaryRequest(PolygonGeometryTest.l()));
        assertThrows(PlanValidationException.class,()->add("Fuera del límite","2","2"));
        validation.updateBoundary(project,new BuildableBoundaryRequest(List.of()));add("Ahora dentro del terreno","2","2");assertTrue(plans.getFloorPlan(project).getBuildableContour().isEmpty());
    }
    @Test void invalidOrConflictingBoundaryChangesKeepTheExistingBoundaryAndRooms() {
        Long id=add("A","0","0");validation.updateBoundary(project,new BuildableBoundaryRequest(box("0","0","4","4")));
        assertThrows(PlanValidationException.class,()->validation.updateBoundary(project,new BuildableBoundaryRequest(box("1","1","3","3"))));
        assertThrows(PlanValidationException.class,()->validation.updateBoundary(project,new BuildableBoundaryRequest(box("0","0","21","20"))));
        assertThrows(InvalidTemplateApplicationException.class,()->validation.updateBoundary(project,new BuildableBoundaryRequest(List.of(p("0","0"),p("4","4"),p("0","4"),p("4","0")))));
        assertEquals(4,plans.getFloorPlan(project).getBuildableContour().size());assertEquals(d("0"),rooms.findById(id).getPositionX());
    }
    @Test void disconnectedGroupsWarnAndAreNotRejected() {
        add("Anexo","0","0");Long b=add("Casa","10","10");var report=validation.inspect(project);
        assertEquals(Status.VALID,report.status());assertTrue(has(report,"DISCONNECTED_SPACES"));
        rooms.updateRoom(b,room("Casa","2","0"));assertFalse(has(validation.inspect(project),"DISCONNECTED_SPACES"));
    }
    @Test void missingTerrainAndUnmeasuredLegacyContoursRemainPendingAndAreNotInvented() {
        projects.updateProject(project,projectRequest(null,null));var req=room("Anterior","0","0");req.setGeometryMode(GeometryMode.LEGACY);req.setShapeType(RoomShapeType.IRREGULAR);req.setWallCount(3);Long id=rooms.createRoom(project,req).getId();
        add("Medido","0","0");var report=validation.inspect(project);assertEquals(Status.INCOMPLETE,report.status());assertTrue(has(report,"LAND_UNKNOWN"));assertTrue(has(report,"LEGACY_CONTOUR_UNKNOWN"));
        assertEquals(RoomShapeType.IRREGULAR,rooms.findById(id).getShapeType());assertTrue(rooms.findById(id).getContour().isEmpty());assertNull(rooms.findById(id).getArea());
    }
    @Test void historicOverlapsAreReportedWithoutRepairingOrDeletingAnything() {
        Long a=add("A","0","0"),b=add("B","3","0");sql.update("update rooms set position_x=1 where id=?",b);
        var report=validation.inspect(project);assertEquals(Status.INVALID,report.status());var issue=report.issues().stream().filter(i->i.code().equals("ROOM_OVERLAP")).findFirst().orElseThrow();assertTrue(issue.roomIds().containsAll(List.of(a,b)));
        assertEquals(d("1"),rooms.findById(b).getPositionX());assertEquals(2,plans.getFloorPlan(project).getRooms().size());
    }
    @Test void wallOpeningsUseBothCoordinatesAndFailedEditsKeepAllIds() {
        Long id=add("A","0","0");var w=walls.create(id,wall(opening(null,"0"),opening(null,"2")));
        assertEquals(Status.VALID,validation.inspect(project).status());var first=w.wall().openings().get(0);var second=w.wall().openings().get(1);
        assertThrows(InvalidTemplateApplicationException.class,()->walls.update(id,w.wall().id(),wall(opening(first.id(),"0"),opening(second.id(),".5"))));assertEquals(w.wall(),walls.list(id).get(0).wall());
        sql.update("update wall_openings set position_y=.5 where id=?",second.id());var report=validation.inspect(project);assertEquals(Status.INVALID,report.status());assertTrue(report.issues().stream().anyMatch(i -> i.code().equals("WALL_GEOMETRY") && i.wallIds().contains(w.wall().id())));
    }
    @Test void surfaceAndLevelConflictsAreExplainedAndDoNotMoveExistingGeometry() {
        Long id=add("A","0","0");var floor=surfaces.create(project,new HorizontalSurfaceRequestDto("Piso",HorizontalSurface.Kind.FLOOR,d("0"),d("0"),d("2"),d("2"),d("0"),d(".1"),List.of(),List.of(new HorizontalSurfaceRequestDto.Attachment(null,id,HorizontalSurface.Component.TOP,d("0"),d("0"),d("2"),d("2")))));
        assertThrows(HorizontalSurfaceConflictException.class,()->rooms.updateRoom(id,room("Movido","3","0")));
        assertEquals(d("0"),rooms.findById(id).getPositionX());assertThrows(HorizontalSurfaceConflictException.class,()->levels.update(project,rooms.findById(id).getLevelId(),new ProjectLevelRequestDto("Baja",d("1"),d("3"))));
        sql.update("update horizontal_surfaces set elevation=1 where id=?",floor.id());var report=validation.inspect(project);assertTrue(report.issues().stream().anyMatch(i -> i.code().equals("SURFACE_GEOMETRY") && i.surfaceIds().contains(floor.id())));
    }
    @Test void sharedWallMoveReportsBothSpacesAndPreservesTheLink() {
        Long a=add("A","0","0"),b=add("B","2","0");var w=walls.create(a,new PhysicalWallRequestDto("Compartido",2,d("0"),d("2"),d("3"),d(".15"),PhysicalWall.StructuralRole.UNDETERMINED,List.of()));walls.share(a,w.wall().id(),new ShareWallRequestDto(b,d("0"),d("2"),4,d("0")));
        var error=assertThrows(PhysicalWallConflictException.class,()->rooms.updateRoom(b,room("B","2.01","0")));assertTrue(error.getMessage().contains("#"+w.wall().id()));assertTrue(error.getMessage().contains("A"));assertTrue(error.getMessage().contains("B"));assertEquals(b,walls.list(a).get(0).wall().sharedRoomId());assertEquals(Status.VALID,validation.inspect(project).status());
    }
    @Test void apiAndFloorPlanExposeTheSameReportAndRejectInvalidRoomWrites() throws Exception {
        Long a=add("A","0","0");
        mvc.perform(post("/api/v1/projects/"+project+"/rooms").contentType("application/json").content("{\"name\":\"B\",\"width\":2,\"length\":2,\"height\":3,\"positionX\":1,\"positionY\":1}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.validation.status").value("INVALID")).andExpect(jsonPath("$.validation.issues[0].code").value("ROOM_OVERLAP"));
        mvc.perform(get("/api/v1/projects/"+project+"/floor-plan/validation")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VALID")).andExpect(jsonPath("$.distanceTolerance").value(.0001));
        mvc.perform(get("/api/v1/projects/"+project+"/floor-plan")).andExpect(status().isOk()).andExpect(jsonPath("$.validation.status").value("VALID"));assertEquals(1,rooms.findAllByProject(project).size());assertNotNull(a);
    }
    @Test void excessPositionPrecisionAndNegativeLandDimensionsAreRejectedByHttp() throws Exception {
        mvc.perform(post("/api/v1/projects/"+project+"/rooms").contentType("application/json").content("{\"name\":\"A\",\"width\":2,\"length\":2,\"height\":3,\"positionX\":0.001,\"positionY\":0}" )).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/projects/"+project).contentType("application/json").content("{\"projectName\":\"X\",\"clientName\":\"Y\",\"status\":\"PENDING\",\"landWidth\":-1,\"landLength\":20}" )).andExpect(status().isBadRequest());assertTrue(rooms.findAllByProject(project).isEmpty());
    }
    @Test void concurrentOverlappingCreatesSerializeAndOnlyOneIsCommitted() throws Exception {
        var executor=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            Callable<Boolean> action=()->{start.await();try {add("Concurrente","0","0");return true;}catch(PlanValidationException ex){return false;}};
            var one=executor.submit(action);var two=executor.submit(action);start.countDown();assertNotEquals(one.get(10,TimeUnit.SECONDS),two.get(10,TimeUnit.SECONDS));assertEquals(1,rooms.findAllByProject(project).size());
        } finally {executor.shutdownNow();}
    }
}
