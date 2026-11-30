package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.InvalidTemplateApplicationException;
import com.acdiorr.buildpilot.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
class RoomEstimationIntegrationTest {
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired RoomEstimationService estimation;
    @Autowired RoomService rooms;
    @Autowired FloorPlanService floorPlan;
    @Autowired ConstructionElementService elements;
    @Autowired ElementMaterialService elementMaterials;
    @Autowired QuotationService quotations;
    @Autowired QuotationPdfService pdf;
    @Autowired ProjectRepository projects;
    @Autowired RoomRepository roomRepository;
    @Autowired MaterialRepository materials;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired ConstructionTemplateService templates;
    @Autowired TemplateMaterialService templateMaterials;
    @Autowired ConstructionTemplateRepository templateRepository;
    Long templateId;
    Long projectId;
    static BigDecimal d(String n) { return new BigDecimal(n); }
    @BeforeEach void setup() {
        projectId=projects.save(Project.builder().projectName("BP-002 test").clientName("Test").status(ProjectStatus.PENDING).build()).getId();
    }
    @AfterEach void cleanup() {
        projects.deleteById(projectId);
        if (templateId != null) templateRepository.deleteById(templateId);
    }
    RoomRequestDto request(String width) {
        return RoomRequestDto.builder().name("Room").shapeType(RoomShapeType.RECTANGLE).wallCount(4)
                .width(d(width)).length(d("5.00")).height(d("3.00")).build();
    }
    RoomEstimationRequestDto openings(RoomOpening... values) {
        var request = new RoomEstimationRequestDto(); request.setOpenings(List.of(values)); return request;
    }
    RoomOpening door() { return RoomOpening.builder().wallNumber(1).type(RoomOpening.OpeningType.DOOR).width(d("1.00")).height(d("2.00")).build(); }
    ConstructionElementResponseDto wall(List<ConstructionElementResponseDto> values) { return values.stream().filter(e -> "WALL_1".equals(e.getGenerationKey())).findFirst().orElseThrow(); }

    @Test void persistsRetriesEditsMaterialsQuotationAndPdfWithoutDuplication() {
        Long roomId=rooms.createRoom(projectId,request("4.00")).getId();
        var first=estimation.estimate(roomId,openings(door()));
        var initialWall=wall(first);
        var material=materials.findAll().get(0);
        var line=elementMaterials.createElementMaterial(initialWall.getId(),material.getId(),ElementMaterialRequestDto.builder()
                .requiredQuantity(d("999")) // ignored for generated surfaces
                .performancePerM2(d("2.0000")).wastePercentage(d("5.00")).build());
        assertEquals(d("20.0000"),line.getRequiredQuantity()); assertEquals(d("21.0000"),line.getFinalQuantity());
        var q=quotations.createQuotation(projectId,QuotationRequestDto.builder().laborCost(d("100")).indirectCost(d("0")).profitMargin(d("10")).build());
        var repeated=estimation.estimate(roomId,openings(door()));
        assertEquals(first.stream().map(ConstructionElementResponseDto::getId).sorted().toList(),repeated.stream().map(ConstructionElementResponseDto::getId).sorted().toList());
        assertEquals(d("10.0000"),wall(repeated).getCalculatedArea());
        rooms.updateRoom(roomId,request("6.00"));
        assertEquals(d("16.0000"),wall(elements.getByRoom(roomId)).getCalculatedArea());
        var updated=elementMaterials.getByConstructionElement(initialWall.getId());
        assertEquals(1,updated.size()); assertEquals(line.getId(),updated.get(0).getId());
        assertEquals(d("33.6000"),updated.get(0).getFinalQuantity());
        assertEquals(d("33.6000").multiply(material.getUnitPrice()).setScale(2),quotations.getByProject(projectId).getMaterialCost());
        assertEquals(q.getId(),quotations.getByProject(projectId).getId());
        assertEquals(1,floorPlan.getFloorPlan(projectId).getRooms().get(0).getOpenings().size());
        assertTrue(pdf.generateQuotationPdf(projectId).length>100);
        estimation.estimate(roomId,openings());
        assertEquals(d("18.0000"),wall(elements.getByRoom(roomId)).getCalculatedArea());
        assertEquals(0,rooms.findById(roomId).getDoorCount());
        elementMaterials.deleteElementMaterial(line.getId());
        assertEquals(d("0.00"),quotations.getByProject(projectId).getMaterialCost());
    }
    @Test void invalidEditsRollbackDimensionsOpeningsAndMaterialState() {
        Long id=rooms.createRoom(projectId,request("4.00")).getId();
        estimation.estimate(id,openings(door()));
        var tooSmall=request("0.50");
        assertThrows(InvalidTemplateApplicationException.class, () -> rooms.updateRoom(id,tooSmall));
        assertEquals(d("4.00"),rooms.findById(id).getWidth());
        var bad=door(); bad.setHeight(d("4.00"));
        assertThrows(InvalidTemplateApplicationException.class, () -> estimation.estimate(id,openings(bad)));
        assertEquals(d("2.00"),rooms.findById(id).getOpenings().get(0).getHeight());
        assertEquals(d("10.0000"),wall(elements.getByRoom(id)).getCalculatedArea());
    }
    @Test void preservesLegacyRowsAndDoesNotDuplicateManualElements() {
        var tx=new TransactionTemplate(transactionManager);
        Long legacy=tx.execute(status -> roomRepository.save(Room.builder().name("Legacy").project(projects.findById(projectId).orElseThrow()).wallCount(3).build()).getId());
        assertNull(rooms.findById(legacy).getHeight());
        assertThrows(InvalidTemplateApplicationException.class, () -> estimation.estimate(legacy,openings()));
        assertTrue(elements.getByRoom(legacy).isEmpty());
        Long id=rooms.createRoom(projectId,request("4.00")).getId();
        elements.createConstructionElement(id,ConstructionElementRequestDto.builder().name("Manual wall").elementType(ElementType.WALL).calculatedArea(d("12")).build());
        assertThrows(InvalidTemplateApplicationException.class, () -> estimation.estimate(id,openings()));
        assertEquals(1,elements.getByRoom(id).size());
    }
    @Test void reusesConfiguredTemplatesAndKeepsRatesWhenRoomChanges() {
        Long id=rooms.createRoom(projectId,request("4.00")).getId();
        Long wallId=wall(estimation.estimate(id,openings())).getId();
        templateId=templates.createConstructionTemplate(ConstructionTemplateRequestDto.builder()
                .name("BP-002 fixture " + projectId).category(ConstructionTemplateCategory.MASONRY)
                .unitType(UnitMeasure.M2).active(true).build()).getId();
        templateMaterials.createTemplateMaterial(templateId,materials.findAll().get(0).getId(),TemplateMaterialRequestDto.builder()
                .quantityPerUnit(d("2.5000")).wastePercentage(d("10.00")).build());
        var applied=elements.applyTemplate(wallId,templateId);
        assertEquals(1,applied.getGeneratedMaterialsCount());
        assertEquals(d("33.0000"),elementMaterials.getByConstructionElement(wallId).get(0).getFinalQuantity());
        rooms.updateRoom(id,request("6.00"));
        assertEquals(d("49.5000"),elementMaterials.getByConstructionElement(wallId).get(0).getFinalQuantity());
        assertThrows(com.acdiorr.buildpilot.exception.ConstructionElementAlreadyMaterializedException.class,
                () -> elements.applyTemplate(wallId,templateId));
        assertEquals(1,elementMaterials.getByConstructionElement(wallId).size());
    }
    @Test void apiRejectsMissingHeightInvalidOpeningsAndNegativeMaterialInputs() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/projects/"+projectId+"/rooms")
                .contentType("application/json").content("{\"name\":\"Room\",\"width\":4,\"length\":5}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        Long id=rooms.createRoom(projectId,request("4.00")).getId();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/rooms/"+id+"/estimation")
                .contentType("application/json").content("{\"openings\":[{\"type\":\"DOOR\",\"wallNumber\":1,\"width\":-1,\"height\":2}]}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/rooms/"+id+"/estimation")
                .contentType("application/json").content("{}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        Long wallId=wall(estimation.estimate(id,openings())).getId();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/construction-elements/"+wallId+"/materials/"+materials.findAll().get(0).getId())
                .contentType("application/json").content("{\"requiredQuantity\":-1,\"performancePerM2\":-1,\"wastePercentage\":-1}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/projects/"+projectId+"/floor-plan"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
    }
    @Test void concurrentRetriesKeepExactlySixStableSlots() throws Exception {
        Long id=rooms.createRoom(projectId,request("4.00")).getId();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var tasks=List.<Callable<List<ConstructionElementResponseDto>>>of(() -> estimation.estimate(id,openings(door())), () -> estimation.estimate(id,openings(door())));
            for(var result:pool.invokeAll(tasks)) assertEquals(6,result.get().size());
            assertEquals(6,elements.getByRoom(id).size());
            assertEquals(d("10.0000"),wall(elements.getByRoom(id)).getCalculatedArea());
        } finally { pool.shutdownNow(); }
    }
}
