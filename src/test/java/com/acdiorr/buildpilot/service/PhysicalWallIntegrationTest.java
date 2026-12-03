package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class PhysicalWallIntegrationTest {
    @Autowired ProjectService projects;
    @Autowired RoomService rooms;
    @Autowired PhysicalWallService walls;
    @Autowired RoomEstimationService legacyEstimator;
    @Autowired ConstructionElementService elements;
    @Autowired ElementMaterialService lines;
    @Autowired QuotationService quotes;
    @Autowired QuotationPdfService pdf;
    @Autowired FloorPlanService plans;
    @Autowired MaterialRepository materials;
    @Autowired RoomRepository roomRepository;
    @Autowired PhysicalWallRepository wallRepository;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate sql;
    Long projectId, materialId;
    static BigDecimal d(String value) { return new BigDecimal(value); }
    @BeforeEach void setup() {
        projectId = projects.createProject(ProjectRequestDto.builder().projectName("BP005").clientName("Test")
                .status(ProjectStatus.PENDING).build()).getId();
        materialId = materials.save(Material.builder().name("BP005 material " + projectId).materialType(MaterialType.OTHER)
                .unitMeasure(UnitMeasure.UNIT).unitPrice(d("10.00")).build()).getId();
    }
    @AfterEach void cleanup() { projects.deleteProject(projectId); materials.deleteById(materialId); }
    RoomRequestDto roomRequest() {
        return RoomRequestDto.builder().name("Terraza").width(d("6.00")).length(d("5.00")).height(d("3.00"))
                .positionX(d("0")).positionY(d("0")).shapeType(RoomShapeType.RECTANGLE).build();
    }
    Long newRoom() { return rooms.createRoom(projectId, roomRequest()).getId(); }
    PhysicalWallRequestDto wall(int side, String offset, String length, PhysicalWallRequestDto.Opening... openings) {
        return new PhysicalWallRequestDto("Muro", side, d(offset), d(length), d("3.00"), d("0.15"),
                PhysicalWall.StructuralRole.UNDETERMINED, List.of(openings));
    }
    PhysicalWallRequestDto.Opening opening(Long id, String x, String y, String width, String height) {
        return new PhysicalWallRequestDto.Opening(id, RoomOpening.OpeningType.WINDOW, d(x), d(y), d(width), d(height));
    }
    Long component(PhysicalWallResponseDto wall, PhysicalWall.Component type) {
        return wall.components().stream().filter(e -> e.getWallComponent() == type).findFirst().orElseThrow().getId();
    }
    ElementMaterialResponseDto assign(Long target, String rate, String waste) {
        return lines.createElementMaterial(target, materialId, ElementMaterialRequestDto.builder().requiredQuantity(d("999"))
                .performancePerM2(d(rate)).wastePercentage(d(waste)).build());
    }
    QuotationResponseDto quote() {
        return quotes.createQuotation(projectId, QuotationRequestDto.builder().laborCost(d("100"))
                .indirectCost(d("20")).profitMargin(d("10")).build());
    }
    @Test void rectangleRemainsRectangleWithZeroThroughFiveIndependentSegmentsAndNoFloorOrCeiling() {
        Long id = newRoom();
        assertEquals(GeometryMode.PHYSICAL_WALLS, rooms.findById(id).getGeometryMode());
        assertEquals(0, rooms.findById(id).getWallCount()); assertTrue(elements.getByRoom(id).isEmpty());
        var first = walls.create(id, wall(1, "0", "2"));
        walls.create(id, wall(1, "3", "2")); // Two disjoint tramos on the same side.
        assertEquals(2, rooms.findById(id).getWallCount());
        walls.create(id, wall(2, "0", "5")); assertEquals(3, rooms.findById(id).getWallCount());
        walls.create(id, wall(3, "0", "6")); assertEquals(4, rooms.findById(id).getWallCount());
        walls.create(id, wall(4, "0", "5")); assertEquals(5, rooms.findById(id).getWallCount());
        assertEquals(RoomShapeType.RECTANGLE, rooms.findById(id).getShapeType());
        assertEquals(15, elements.getByRoom(id).size());
        assertTrue(elements.getByRoom(id).stream().allMatch(e -> e.getElementType() == ElementType.WALL));
        var oldRequest = new RoomEstimationRequestDto(); oldRequest.setOpenings(List.of());
        assertThrows(InvalidTemplateApplicationException.class, () -> legacyEstimator.estimate(id, oldRequest));
        assertThrows(InvalidTemplateApplicationException.class, () -> walls.create(id, wall(1, "1", "2")));
        assertEquals(5, walls.list(id).size());
        assertEquals(3, first.components().stream().map(ConstructionElementResponseDto::getId).distinct().count());
        assertEquals(5, plans.getFloorPlan(projectId).getRooms().get(0).getWalls().size());
    }
    @Test void openingsAreUniquePositionedAndStableWhileBodyAndFacesHaveIndependentQuantitiesAndCosts() {
        Long id = newRoom();
        var saved = walls.create(id, wall(1, "0", "6", opening(null,"1","0","1","1"), opening(null,"1","2","1","1")));
        assertEquals(d("16.0000"), saved.netArea()); assertEquals(d("2.400000"), saved.geometricVolume());
        assertEquals(2, rooms.findById(id).getWindowCount());
        var body = assign(component(saved, PhysicalWall.Component.BODY), "2", "5");
        var face = assign(component(saved, PhysicalWall.Component.FACE_A), "0.5", "0");
        assertEquals(d("33.6000"), body.getFinalQuantity()); assertEquals(d("336.00"), body.getCalculatedCost());
        assertEquals(d("8.0000"), face.getFinalQuantity()); assertTrue(lines.getByConstructionElement(component(saved, PhysicalWall.Component.FACE_B)).isEmpty());
        var q = quote(); assertEquals(d("416.00"), q.getMaterialCost());
        var a = saved.wall().openings().get(0); var b = saved.wall().openings().get(1);
        var changed = walls.update(id, saved.wall().id(), wall(1,"0","6",
                opening(a.id(),"1","0","1.5","1"), opening(b.id(),"1","2","1","1")));
        assertEquals(List.of(a.id(),b.id()), changed.wall().openings().stream().map(PhysicalWallGeometryDto.Opening::id).toList());
        assertEquals(saved.components().stream().map(ConstructionElementResponseDto::getId).toList(), changed.components().stream().map(ConstructionElementResponseDto::getId).toList());
        assertEquals(d("15.5000"), changed.netArea());
        assertEquals(body.getId(), lines.getByConstructionElement(component(saved, PhysicalWall.Component.BODY)).get(0).getId());
        assertEquals(d("403.00"), quotes.getById(q.getId()).getMaterialCost());
        assertEquals(d("575.30"), quotes.getById(q.getId()).getTotalCost());
        assertTrue(pdf.generateQuotationPdf(projectId).length > 100);
    }
    @Test void invalidOpeningAndDimensionEditsRollbackWallsRoomsAndMaterialLines() {
        Long id = newRoom();
        var saved = walls.create(id, wall(1,"0","6", opening(null,"1","0","1","1")));
        var body = assign(component(saved, PhysicalWall.Component.BODY),"2","0"); var q = quote();
        assertThrows(InvalidTemplateApplicationException.class, () -> walls.update(id,saved.wall().id(), wall(1,"0","6",
                opening(saved.wall().openings().get(0).id(),"1","0","1","1"), opening(null,"1.5","0.5","1","1"))));
        assertThrows(InvalidTemplateApplicationException.class, () -> walls.update(id,saved.wall().id(), wall(1,"0","6",opening(null,"5.5","0","1","1"))));
        var small = roomRequest(); small.setWidth(d("2"));
        assertThrows(InvalidTemplateApplicationException.class, () -> rooms.updateRoom(id,small));
        assertEquals(d("6.00"), rooms.findById(id).getWidth());
        assertEquals(1, walls.list(id).get(0).wall().openings().size());
        assertEquals(body.getFinalQuantity(), lines.getByConstructionElement(component(saved,PhysicalWall.Component.BODY)).get(0).getFinalQuantity());
        assertEquals(q.getMaterialCost(), quotes.getById(q.getId()).getMaterialCost());
    }
    @Test void componentCrudAndWrongRoomOrOpeningIdsCannotBypassOwnership() {
        Long id = newRoom(); var otherRequest=roomRequest();otherRequest.setPositionX(d("8"));Long other=rooms.createRoom(projectId,otherRequest).getId();
        var a = walls.create(id,wall(1,"0","6",opening(null,"1","0","1","1")));
        var b = walls.create(other,wall(1,"0","6",opening(null,"1","0","1","1")));
        assertThrows(PhysicalWallNotFoundException.class, () -> walls.update(other,a.wall().id(),wall(1,"0","6")));
        assertThrows(PhysicalWallNotFoundException.class, () -> walls.update(id,a.wall().id(),wall(1,"0","6",opening(b.wall().openings().get(0).id(),"1","0","1","1"))));
        Long target = component(a,PhysicalWall.Component.FACE_A);
        assertThrows(InvalidTemplateApplicationException.class, () -> elements.deleteConstructionElement(target));
        assertThrows(InvalidTemplateApplicationException.class, () -> elements.updateConstructionElement(target,
                ConstructionElementRequestDto.builder().name("Hijack").elementType(ElementType.WALL).calculatedArea(d("999")).build()));
        assertThrows(PhysicalWallConflictException.class, () -> elements.createConstructionElement(id,
                ConstructionElementRequestDto.builder().name("Duplicate wall").elementType(ElementType.WALL).calculatedArea(d("10")).build()));
        assertThrows(InvalidTemplateApplicationException.class, () -> lines.createElementMaterial(target,materialId,
                ElementMaterialRequestDto.builder().requiredQuantity(d("1")).build()));
        assertTrue(lines.getByConstructionElement(target).isEmpty());
    }
    @Test void deletionRequiresExplicitMaterialConfirmationAndRoomDeletionCascadesTheRemainingWalls() {
        Long id = newRoom();
        var first = walls.create(id,wall(1,"0","6",opening(null,"1","0","1","1")));
        var second = walls.create(id,wall(2,"0","5"));
        assign(component(first,PhysicalWall.Component.BODY),"2","0"); var q = quote();
        assertThrows(PhysicalWallConflictException.class, () -> walls.delete(id,first.wall().id(),false));
        assertEquals(2,walls.list(id).size());
        walls.delete(id,first.wall().id(),true);
        assertEquals(1,rooms.findById(id).getWallCount()); assertEquals(0,rooms.findById(id).getWindowCount());
        assertEquals(d("0.00"),quotes.getById(q.getId()).getMaterialCost());
        assertEquals(second.wall().id(),walls.list(id).get(0).wall().id());
        rooms.deleteRoom(id);
        assertFalse(wallRepository.existsById(second.wall().id()));
        assertEquals(0L,sql.queryForObject("select count(*) from wall_openings where wall_id=?",Long.class,first.wall().id()));
    }
    @Test void legacyDataIsNotConvertedButAnExplicitEmptyRoomCanAdoptTheNewModel() {
        var request = roomRequest(); request.setGeometryMode(GeometryMode.LEGACY);
        Long legacy = rooms.createRoom(projectId,request).getId();
        var old = new RoomEstimationRequestDto(); old.setOpenings(List.of());
        var existing = legacyEstimator.estimate(legacy,old);
        assertThrows(PhysicalWallConflictException.class, () -> walls.initialize(legacy));
        assertEquals(GeometryMode.LEGACY,rooms.findById(legacy).getGeometryMode());
        assertEquals(existing.stream().map(ConstructionElementResponseDto::getId).toList(),elements.getByRoom(legacy).stream().map(ConstructionElementResponseDto::getId).toList());
        request.setPositionX(d("8"));
        Long empty = rooms.createRoom(projectId,request).getId(); walls.initialize(empty); walls.initialize(empty);
        assertEquals(GeometryMode.PHYSICAL_WALLS,rooms.findById(empty).getGeometryMode());
        assertEquals(0,rooms.findById(empty).getWallCount()); assertTrue(elements.getByRoom(empty).isEmpty());
        assertTrue(walls.list(legacy).isEmpty());
        var switchMode = roomRequest(); switchMode.setGeometryMode(GeometryMode.PHYSICAL_WALLS);
        assertThrows(PhysicalWallConflictException.class, () -> rooms.updateRoom(legacy,switchMode));
    }
    @Test void renamingAndThicknessChangesPreservePricesUntilExplicitReestimation() {
        Long id = newRoom(); var saved = walls.create(id,wall(1,"0","6"));
        var line = assign(component(saved,PhysicalWall.Component.BODY),"2","0"); var q = quote();
        var material = materials.findById(materialId).orElseThrow(); material.setUnitPrice(d("20.00")); materials.save(material);
        walls.update(id,saved.wall().id(),new PhysicalWallRequestDto("Renamed",1,d("0"),d("6"),d("3"),d("0.20"),PhysicalWall.StructuralRole.LOAD_BEARING_PROPOSED,List.of()));
        assertEquals(line.getCalculatedCost(),quotes.getById(q.getId()).getMaterialCost());
        walls.reestimate(id);
        assertEquals(d("720.00"),quotes.getById(q.getId()).getMaterialCost());
    }
    @Test void concurrentIdenticalSegmentsCannotDuplicateAndMaterialAssignmentSeesLatestArea() throws Exception {
        Long id = newRoom(); ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> create = () -> { try { walls.create(id,wall(1,"0","6")); return true; }
                catch (InvalidTemplateApplicationException expected) { return false; } };
            long successes = 0; for (var result : pool.invokeAll(List.of(create,create))) if (result.get()) successes++;
            assertEquals(1,successes); var saved = walls.list(id).get(0);
            var jobs = List.<Callable<Object>>of(
                    () -> assign(component(saved,PhysicalWall.Component.BODY),"2","0"),
                    () -> walls.update(id,saved.wall().id(),new PhysicalWallRequestDto("Muro",1,d("0"),d("6"),d("2"),d("0.15"),PhysicalWall.StructuralRole.PARTITION,List.of())));
            for (var result : pool.invokeAll(jobs)) result.get();
            assertEquals(3,elements.getByRoom(id).size());
            assertEquals(d("24.0000"),lines.getByConstructionElement(component(saved,PhysicalWall.Component.BODY)).get(0).getFinalQuantity());
        } finally { pool.shutdownNow(); }
    }
    @Test void apiValidatesMeasuresRolesAndCrossRoomAccess() throws Exception {
        Long id = newRoom();
        String path = "/api/v1/rooms/" + id + "/walls";
        mvc.perform(post(path).contentType("application/json").content("""
                {"name":"Bad","sideNumber":1,"offset":0,"length":2,"height":3,"structuralRole":"PARTITION","openings":[]}
                """)).andExpect(status().isBadRequest());
        mvc.perform(post(path).contentType("application/json").content("""
                {"name":"Bad","sideNumber":1,"offset":0,"length":2,"height":3,"thickness":0.15,"structuralRole":"LOAD_BEARING_REVIEWED","openings":[]}
                """)).andExpect(status().isBadRequest());
        mvc.perform(post(path).contentType("application/json").content("""
                {"name":"Good","sideNumber":1,"offset":0,"length":2,"height":3,"thickness":0.15,"structuralRole":"UNDETERMINED","openings":[]}
                """)).andExpect(status().isCreated()).andExpect(jsonPath("$.components.length()").value(3));
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$[0].wall.thickness").value(0.15));
        assertEquals(1,rooms.findById(id).getWallCount());
    }
}
