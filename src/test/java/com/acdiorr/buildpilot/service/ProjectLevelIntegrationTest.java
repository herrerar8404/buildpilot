package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.ProjectStatus;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ProjectLevelIntegrationTest {
    @Autowired ProjectService projects;
    @Autowired ProjectLevelService levels;
    @Autowired RoomService rooms;
    @Autowired FloorPlanService plans;
    @Autowired RoomEstimationService estimation;
    @Autowired ElementMaterialService lines;
    @Autowired MaterialRepository materials;
    @Autowired QuotationService quotes;
    @Autowired MockMvc mvc;
    Long projectId;
    Long secondProjectId;
    Long fixtureMaterialId;
    @Autowired org.springframework.jdbc.core.JdbcTemplate sql;
    static BigDecimal d(String value) { return new BigDecimal(value); }
    @BeforeEach void setup() {
        projectId = newProject("BP004");
    }
    Long newProject(String name) {
        return projects.createProject(ProjectRequestDto.builder().projectName(name).clientName("Fixture")
                .status(ProjectStatus.PENDING).build()).getId();
    }
    @AfterEach void cleanup() {
        projects.deleteProject(projectId);
        if (secondProjectId != null) projects.deleteProject(secondProjectId);
        if (fixtureMaterialId != null) materials.deleteById(fixtureMaterialId);
    }
    ProjectLevelRequestDto upperRequest() { return new ProjectLevelRequestDto("Planta alta", d("3.20"), null); }
    RoomRequestDto room(String name, Long levelId) {
        return RoomRequestDto.builder().geometryMode(com.acdiorr.buildpilot.entity.enums.GeometryMode.LEGACY).name(name).width(d("4")).length(d("5")).height(d("3"))
                .positionX(d("0")).positionY(d("0")).levelId(levelId).build();
    }
    @Test void newProjectHasReferenceLevelAndUpperDimensionsAreNeverInvented() {
        var first = levels.list(projectId).get(0);
        assertEquals("Planta baja", first.name());
        assertEquals(0, first.levelIndex()); assertTrue(first.referenceElevation());
        assertEquals(0, first.elevation().compareTo(BigDecimal.ZERO)); assertNull(first.height());
        var upper = levels.create(projectId, new ProjectLevelRequestDto("Planta alta", null, null));
        assertNull(upper.elevation()); assertNull(upper.height()); assertFalse(upper.referenceElevation());
        var changed = levels.update(projectId, upper.id(), upperRequest());
        assertEquals(d("3.20"), changed.elevation()); assertNull(changed.height());
        var renamed = levels.update(projectId, first.id(), new ProjectLevelRequestDto("PB", d("0.00"), null));
        assertTrue(renamed.referenceElevation());
        assertThrows(ProjectLevelConflictException.class, () -> levels.create(projectId, upperRequest()));
        assertThrows(ProjectLevelConflictException.class, () -> levels.update(projectId, upper.id(),
                new ProjectLevelRequestDto("PA", d("-1"), null)));
        assertEquals(d("3.20"), levels.get(projectId, upper.id()).elevation());
    }
    @Test void sameCoordinatesOnDifferentLevelsAndRoomMovePreserveGeometryMaterialsAndQuotation() throws Exception {
        var lower = levels.list(projectId).get(0);
        var upper = levels.create(projectId, upperRequest());
        var a = rooms.createRoom(projectId, room("Habitación", lower.id()));
        var b = rooms.createRoom(projectId, room("Habitación", upper.id()));
        assertEquals(a.getPositionX(), b.getPositionX()); assertEquals(a.getPositionY(), b.getPositionY());
        assertEquals(2, plans.getFloorPlan(projectId).getRooms().size());
        assertEquals(List.of(a.getId()), plans.getFloorPlan(projectId, lower.id()).getRooms().stream().map(FloorPlanRoomDto::getId).toList());
        var request = new RoomEstimationRequestDto(); request.setOpenings(List.of());
        var surfaces = estimation.estimate(a.getId(), request);
        var wall = surfaces.get(0);
        var material = materials.save(Material.builder().name("BP004 move " + projectId)
                .materialType(com.acdiorr.buildpilot.entity.enums.MaterialType.OTHER)
                .unitMeasure(com.acdiorr.buildpilot.entity.enums.UnitMeasure.M2).unitPrice(d("10.00")).build());
        fixtureMaterialId = material.getId();
        var line = lines.createElementMaterial(wall.getId(), material.getId(),
                ElementMaterialRequestDto.builder().requiredQuantity(d("1")).performancePerM2(d("2")).wastePercentage(d("5")).build());
        var quote = quotes.createQuotation(projectId, QuotationRequestDto.builder().laborCost(d("100"))
                .indirectCost(d("20")).profitMargin(d("10")).build());
        material.setUnitPrice(d("20.00")); materials.save(material);
        assertThrows(com.acdiorr.buildpilot.exception.PlanValidationException.class, () -> rooms.updateRoom(a.getId(),room("Habitación",upper.id())));
        var move=room("Habitación",upper.id());move.setPositionX(d("4"));
        var moved = rooms.updateRoom(a.getId(), move);
        assertEquals(upper.id(), moved.getLevelId()); assertEquals(0, d("4.00").compareTo(moved.getWidth()));
        assertEquals(0, d("3.00").compareTo(moved.getHeight())); assertEquals(line.getId(), lines.getByConstructionElement(wall.getId()).get(0).getId());
        assertEquals(quote.getTotalCost(), quotes.getById(quote.getId()).getTotalCost());
        assertTrue(quotes.getById(quote.getId()).getRooms().stream().allMatch(r -> upper.id().equals(r.levelId())));
        assertEquals(0, plans.getFloorPlan(projectId, lower.id()).getRooms().size());
        assertEquals(2, plans.getFloorPlan(projectId, upper.id()).getRooms().size());
        // Omitting level on a legacy update preserves its current assignment.
        var rename=room("Renamed",null);rename.setPositionX(d("4"));
        assertEquals(upper.id(), rooms.updateRoom(a.getId(), rename).getLevelId());
        mvc.perform(get("/api/v1/projects/" + projectId + "/floor-plan").param("levelId", upper.id().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.selectedLevelId").value(upper.id()))
                .andExpect(jsonPath("$.rooms.length()").value(2)).andExpect(jsonPath("$.levels.length()").value(2));
    }
    @Test void levelDeletionRequiresExplicitContentConfirmationAndKeepsOtherPlant() throws Exception {
        var lower = levels.list(projectId).get(0);
        var upper = levels.create(projectId, upperRequest());
        var remaining = rooms.createRoom(projectId, room("Downstairs", lower.id()));
        var removed = rooms.createRoom(projectId, room("Upstairs", upper.id()));
        var request = new RoomEstimationRequestDto(); request.setOpenings(List.of());
        var wall = estimation.estimate(removed.getId(), request).get(0);
        lines.createElementMaterial(wall.getId(), materials.findAll().get(0).getId(),
                ElementMaterialRequestDto.builder().requiredQuantity(d("1")).performancePerM2(d("2")).wastePercentage(d("0")).build());
        var quote = quotes.createQuotation(projectId, QuotationRequestDto.builder().laborCost(d("0"))
                .indirectCost(d("0")).profitMargin(d("0")).build());
        mvc.perform(delete("/api/v1/projects/" + projectId + "/levels/" + upper.id()))
                .andExpect(status().isConflict());
        assertEquals(upper.id(), rooms.findById(removed.getId()).getLevelId());
        mvc.perform(delete("/api/v1/projects/" + projectId + "/levels/" + upper.id()).param("deleteRooms", "true"))
                .andExpect(status().isNoContent());
        assertThrows(RoomNotFoundException.class, () -> rooms.findById(removed.getId()));
        assertEquals(remaining.getId(), rooms.findById(remaining.getId()).getId());
        assertEquals(d("0.00"), quotes.getById(quote.getId()).getMaterialCost());
        assertEquals(1, levels.list(projectId).size());
        assertThrows(ProjectLevelConflictException.class, () -> levels.delete(projectId, lower.id(), true));
    }
    @Test void wrongProjectLevelAndInvalidInputsNeverMutateExistingRooms() throws Exception {
        secondProjectId = newProject("Other project");
        var foreign = levels.list(secondProjectId).get(0);
        var existing = rooms.createRoom(projectId, room("Original", null));
        assertThrows(ProjectLevelNotFoundException.class, () -> rooms.createRoom(projectId, room("Wrong", foreign.id())));
        assertThrows(ProjectLevelNotFoundException.class, () -> rooms.updateRoom(existing.getId(), room("Wrong", foreign.id())));
        assertEquals("Original", rooms.findById(existing.getId()).getName());
        assertThrows(ProjectLevelNotFoundException.class, () -> plans.getFloorPlan(projectId, foreign.id()));
        mvc.perform(post("/api/v1/projects/" + projectId + "/levels").contentType("application/json")
                .content("""
                        {"name":" ","height":-1}
                        """))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/projects/" + projectId + "/levels").contentType("application/json")
                .content("{\"name\":\"Upper\",\"elevation\":3.123}"))
                .andExpect(status().isBadRequest());
        assertEquals(1, levels.list(projectId).size());
    }
    @Test void databaseRejectsCrossProjectAssignmentsAndExtraLevelSlots() {
        secondProjectId = newProject("Other project");
        var foreign = levels.list(secondProjectId).get(0);
        var existing = rooms.createRoom(projectId, room("Protected", null));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> sql.update("update rooms set level_id=? where id=?", foreign.id(), existing.getId()));
        assertEquals(existing.getLevelId(), rooms.findById(existing.getId()).getLevelId());
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> sql.update("insert into project_levels(project_id,level_index,name) values (?,2,'Third')", projectId));
    }

    @Test void concurrentCreatesCannotExceedTwoLevels() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> create = () -> {
                try { levels.create(projectId, upperRequest()); return true; }
                catch (ProjectLevelConflictException expected) { return false; }
            };
            var results = pool.invokeAll(List.of(create, create));
            long successes = 0;
            for (var result : results) if (result.get()) successes++;
            assertEquals(1, successes); assertEquals(2, levels.list(projectId).size());
        } finally { pool.shutdownNow(); }
    }
}
