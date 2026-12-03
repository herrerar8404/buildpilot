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
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class SharedWallIntegrationTest {
    @Autowired ProjectService projects;
    @Autowired ProjectLevelService levels;
    @Autowired RoomService rooms;
    @Autowired PhysicalWallService walls;
    @Autowired ElementMaterialService lines;
    @Autowired ConstructionElementService elements;
    @Autowired QuotationService quotes;
    @Autowired QuotationPdfService pdf;
    @Autowired FloorPlanService plans;
    @Autowired MaterialRepository materials;
    @Autowired MockMvc mvc;
    Long project, material, a, b;
    static BigDecimal d(String value) { return new BigDecimal(value).setScale(2); }
    @BeforeEach void setup() {
        project = projects.createProject(ProjectRequestDto.builder().projectName("BP006").clientName("Test").status(ProjectStatus.PENDING).build()).getId();
        material = materials.save(Material.builder().name("BP006 " + project).materialType(MaterialType.OTHER).unitMeasure(UnitMeasure.UNIT).unitPrice(d("10")).build()).getId();
        a = room("A", "0", "0", "5"); b = room("B", "4", "0", "5");
    }
    @AfterEach void cleanup() { projects.deleteProject(project); materials.deleteById(material); }
    RoomRequestDto roomRequest(String name, String x, String y, String length) {
        return RoomRequestDto.builder().name(name).shapeType(RoomShapeType.RECTANGLE).width(d("4")).length(d(length)).height(d("2"))
                .positionX(d(x)).positionY(d(y)).build();
    }
    Long room(String name, String x, String y, String length) { return rooms.createRoom(project, roomRequest(name,x,y,length)).getId(); }
    PhysicalWallRequestDto wall(int side, String offset, String length, PhysicalWallRequestDto.Opening... openings) {
        return new PhysicalWallRequestDto("Medianero", side, d(offset),d(length),d("2"),d("0.15"),PhysicalWall.StructuralRole.UNDETERMINED,List.of(openings));
    }
    ShareWallRequestDto share(Long target, String from, String length, String offset) { return new ShareWallRequestDto(target,d(from),d(length),4,d(offset)); }
    Long component(PhysicalWallResponseDto wall, PhysicalWall.Component type) {
        return wall.components().stream().filter(c -> c.getWallComponent()==type).findFirst().orElseThrow().getId();
    }
    void assign(PhysicalWallResponseDto wall, PhysicalWall.Component type, String rate) {
        lines.createElementMaterial(component(wall,type), material,ElementMaterialRequestDto.builder().requiredQuantity(d("1")).performancePerM2(d(rate)).wastePercentage(d("0")).build());
    }
    QuotationResponseDto quote() {
        return quotes.createQuotation(project,QuotationRequestDto.builder().laborCost(d("0")).indirectCost(d("0")).profitMargin(d("0")).build());
    }
    BigDecimal subtotal(QuotationResponseDto q, Long room) { return q.getRooms().stream().filter(r -> r.id().equals(room)).findFirst().orElseThrow().materialCost(); }
    void amount(String value, BigDecimal actual) { assertEquals(0,d(value).compareTo(actual)); }

    @Test void oneBodyAndIndependentFacesProduce1200Plus300AndStableRepeatedLink() {
        var original=walls.create(a,wall(2,"0","5"));
        assign(original,PhysicalWall.Component.BODY,"10"); assign(original,PhysicalWall.Component.FACE_A,"2"); assign(original,PhysicalWall.Component.FACE_B,"3");
        quote(); var request=share(b,"0","5","0");
        var shared=walls.share(a,original.wall().id(),request);
        assertEquals(a,shared.wall().ownerRoomId()); assertEquals(b,shared.wall().sharedRoomId());
        assertEquals(4,walls.list(b).get(0).wall().sideNumber());
        assertEquals(original.wall().id(),walls.list(b).get(0).wall().id());
        assertEquals(shared.wall(), walls.share(a,original.wall().id(),request).wall());
        for(int i=0;i<2;i++) { walls.reestimate(b); var q=quotes.getByProject(project); amount("1200",subtotal(q,a));amount("300",subtotal(q,b));amount("1500",q.getMaterialCost()); }
        assertEquals(2,elements.getByRoom(a).size());assertEquals(1,elements.getByRoom(b).size());
        assertEquals(1,plans.getFloorPlan(project).getRooms().stream().filter(r -> r.getId().equals(b)).findFirst().orElseThrow().getWalls().size());
        assertTrue(pdf.generateQuotationPdf(project).length>100);
    }

    @Test void existingDestinationInteriorFinishMovesWithoutDuplicatingBodyOrMaterialIds() {
        var source=walls.create(a,wall(2,"0","5")); var destination=walls.create(b,wall(4,"0","5"));
        assign(source,PhysicalWall.Component.BODY,"10"); assign(source,PhysicalWall.Component.FACE_A,"2"); assign(destination,PhysicalWall.Component.FACE_A,"3");
        var oldLine=lines.getByConstructionElement(component(destination,PhysicalWall.Component.FACE_A)).get(0);
        var shared=walls.share(a,source.wall().id(),share(b,"0","5","0"));
        assertEquals(oldLine.getId(),lines.getByConstructionElement(component(shared,PhysicalWall.Component.FACE_B)).get(0).getId());
        amount("1500",quote().getMaterialCost());assertEquals(1,walls.list(a).size());assertEquals(1,walls.list(b).size());
    }

    @Test void conflictingCommonMaterialsOrFinishesRejectLinkWithoutChangingEitherWall() {
        var source=walls.create(a,wall(2,"0","5")); var destination=walls.create(b,wall(4,"0","5"));
        assign(destination,PhysicalWall.Component.BODY,"10");
        assertThrows(PhysicalWallConflictException.class,()->walls.share(a,source.wall().id(),share(b,"0","5","0")));
        assertNull(walls.get(a,source.wall().id()).wall().sharedRoomId());assertEquals(destination.wall().id(),walls.list(b).get(0).wall().id());
        lines.deleteElementMaterial(lines.getByConstructionElement(component(destination,PhysicalWall.Component.BODY)).get(0).getId());
        assign(source,PhysicalWall.Component.FACE_B,"2");assign(destination,PhysicalWall.Component.FACE_A,"3");
        assertThrows(PhysicalWallConflictException.class,()->walls.share(a,source.wall().id(),share(b,"0","5","0")));
        assertEquals(3,elements.getByRoom(a).size());assertEquals(3,elements.getByRoom(b).size());
    }

    @Test void partialSharingSplitsBothWallsAndPreservesRecipesCostsAndOpeningsOutsideTheCommonSegment() {
        var opening=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d("0.1"),d("0"),d("0.5"),d("1"));
        var source=walls.create(a,wall(2,"0","5",opening));var destination=walls.create(b,wall(4,"0","5"));
        assign(source,PhysicalWall.Component.BODY,"10");assign(destination,PhysicalWall.Component.FACE_A,"3");
        Long openingId=source.wall().openings().get(0).id();
        amount("1250",quote().getMaterialCost());
        // Splitting/linking must not silently reprice recipes when the catalog changed.
        var changedMaterial=materials.findById(material).orElseThrow();changedMaterial.setUnitPrice(d("100"));materials.save(changedMaterial);
        var shared=walls.share(a,source.wall().id(),share(b,"1","3","1"));
        amount("3",shared.wall().length());amount("1",shared.wall().offset());
        assertEquals(3,walls.list(a).size());assertEquals(3,walls.list(b).size());
        assertEquals(1,walls.list(a).stream().flatMap(w -> w.wall().openings().stream()).filter(o -> o.id().equals(openingId)).count());
        amount("1250",quotes.getByProject(project).getMaterialCost());
        assertEquals(source.wall().id(),shared.wall().id());
        assertEquals(shared.wall().id(),walls.share(a,source.wall().id(),share(b,"1","3","1")).wall().id());
    }

    @Test void boundaryCrossingOpeningRollsBackSplitAndForeignOrNoncoincidentRoomsAreRejected() {
        var opening=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.DOOR,d("0.5"),d("0"),d("1"),d("1"));
        var source=walls.create(a,wall(2,"0","5",opening));
        assertThrows(PhysicalWallConflictException.class,()->walls.share(a,source.wall().id(),share(b,"1","3","1")));
        assertEquals(source.wall(),walls.get(a,source.wall().id()).wall());assertTrue(walls.list(b).isEmpty());
        Long c=room("C","10","0","5");
        assertThrows(PhysicalWallConflictException.class,()->walls.share(a,source.wall().id(),share(c,"0","5","0")));
        assertThrows(PhysicalWallConflictException.class,()->walls.share(a,source.wall().id(),share(a,"0","5","0")));
        var upper=levels.create(project,new ProjectLevelRequestDto("Alta",d("3"),d("2")));
        var request=roomRequest("Arriba","4","0","5");request.setLevelId(upper.id());Long up=rooms.createRoom(project,request).getId();
        assertThrows(PhysicalWallConflictException.class,()->walls.share(a,source.wall().id(),share(up,"0","5","0")));
    }

    @Test void editsFromEitherRoomUpdateTheSingleOpeningAndIncompatibleRoomMovesRollback() {
        var original=walls.create(a,wall(2,"0","5"));walls.share(a,original.wall().id(),share(b,"0","5","0"));
        var opening=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d("1"),d("0"),d("1"),d("1"));
        var edited=walls.update(b,original.wall().id(),wall(4,"0","5",opening));
        amount("9",edited.netArea());assertEquals(edited.wall().openings(),walls.get(a,original.wall().id()).wall().openings());
        assertEquals(1,rooms.findById(a).getWindowCount());assertEquals(1,rooms.findById(b).getWindowCount());
        assertThrows(PhysicalWallConflictException.class,()->rooms.updateRoom(b,roomRequest("B","4.1","0","5")));
        amount("4",rooms.findById(b).getPositionX());
        assertThrows(PhysicalWallConflictException.class,()->walls.delete(a,original.wall().id(),true));
    }

    @Test void ownerDeletionReassignsBodyAndSurvivingFinishWhileKeepingWallAndOpeningIds() {
        var opening=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d("1"),d("0"),d("1"),d("1"));
        var source=walls.create(a,wall(2,"0","5",opening));
        assign(source,PhysicalWall.Component.BODY,"10");assign(source,PhysicalWall.Component.FACE_A,"2");assign(source,PhysicalWall.Component.FACE_B,"3");
        walls.share(a,source.wall().id(),share(b,"0","5","0"));quote();rooms.deleteRoom(a);
        var surviving=walls.list(b).get(0);
        assertEquals(source.wall().id(),surviving.wall().id());assertEquals(b,surviving.wall().ownerRoomId());assertNull(surviving.wall().sharedRoomId());
        assertEquals(source.wall().openings(),surviving.wall().openings());
        assertEquals(component(source,PhysicalWall.Component.BODY),component(surviving,PhysicalWall.Component.BODY));
        assertEquals(component(source,PhysicalWall.Component.FACE_B),component(surviving,PhysicalWall.Component.FACE_A));
        amount("1170",quotes.getByProject(project).getMaterialCost());assertEquals(3,elements.getByRoom(b).size());
    }

    @Test void destinationDeletionRemovesOnlyItsFinishesAndLevelDeletionCascadesRelationships() {
        var source=walls.create(a,wall(2,"0","5"));assign(source,PhysicalWall.Component.BODY,"10");assign(source,PhysicalWall.Component.FACE_A,"2");assign(source,PhysicalWall.Component.FACE_B,"3");
        walls.share(a,source.wall().id(),share(b,"0","5","0"));quote();rooms.deleteRoom(b);
        amount("1200",quotes.getByProject(project).getMaterialCost());assertEquals(3,elements.getByRoom(a).size());
        var ground=levels.list(project).get(0);levels.create(project,new ProjectLevelRequestDto("Alta",d("3"),d("2")));
        levels.delete(project,ground.id(),true);assertTrue(rooms.findAllByProject(project).isEmpty());amount("0",quotes.getByProject(project).getMaterialCost());
    }

    @Test void unshareIsExplicitIdempotentAndPreservesRecipesOnTheOwner() {
        var source=walls.create(a,wall(2,"0","5"));assign(source,PhysicalWall.Component.FACE_B,"3");walls.share(a,source.wall().id(),share(b,"0","5","0"));quote();
        assertThrows(PhysicalWallConflictException.class,()->walls.unshare(b,source.wall().id()));
        walls.unshare(a,source.wall().id());walls.unshare(a,source.wall().id());
        assertTrue(walls.list(b).isEmpty());assertEquals(0,rooms.findById(b).getWallCount());
        amount("300",subtotal(quotes.getByProject(project),a));amount("0",subtotal(quotes.getByProject(project),b));
    }

    @Test void destinationOpeningsTransferWithTheirIdsAndDuplicateDefinitionsBecomeOneCanonicalOpening() {
        var opening=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d("1"),d("0"),d("1"),d("1"));
        var source=walls.create(a,wall(2,"0","5"));var destination=walls.create(b,wall(4,"0","5",opening));
        assign(source,PhysicalWall.Component.BODY,"10");assign(destination,PhysicalWall.Component.FACE_A,"3");
        Long id=destination.wall().openings().get(0).id();
        var shared=walls.share(a,source.wall().id(),share(b,"0","5","0"));
        assertEquals(id,shared.wall().openings().get(0).id());amount("9",shared.netArea());amount("1170",quote().getMaterialCost());
        walls.unshare(a,source.wall().id());
        var duplicate=walls.create(b,wall(4,"0","5",opening));
        assertNotEquals(id,duplicate.wall().openings().get(0).id());
        var linkedAgain=walls.share(a,source.wall().id(),share(b,"0","5","0"));
        assertEquals(List.of(id),linkedAgain.wall().openings().stream().map(PhysicalWallGeometryDto.Opening::id).toList());
        assertEquals(1,rooms.findById(a).getWindowCount());assertEquals(1,rooms.findById(b).getWindowCount());
    }

    @Test void concurrentLinksRemainSingleAndHttpReturnsProjectedOwnershipAndValidatesInput() throws Exception {
        var source=walls.create(a,wall(2,"0","5"));var executor=Executors.newFixedThreadPool(2);
        try {
            var tasks=List.<Callable<Long>>of(()->walls.share(a,source.wall().id(),share(b,"0","5","0")).wall().id(),()->walls.share(a,source.wall().id(),share(b,"0","5","0")).wall().id());
            for(var future:executor.invokeAll(tasks))assertEquals(source.wall().id(),future.get(10,TimeUnit.SECONDS));
        } finally { executor.shutdownNow(); }
        assertEquals(1,walls.list(a).size());assertEquals(1,walls.list(b).size());assertEquals(3,elements.getByRoom(a).size()+elements.getByRoom(b).size());
        mvc.perform(get("/api/v1/rooms/"+b+"/walls")).andExpect(status().isOk()).andExpect(jsonPath("$[0].wall.ownerRoomId").value(a))
                .andExpect(jsonPath("$[0].wall.sharedRoomId").value(b)).andExpect(jsonPath("$[0].wall.sideNumber").value(4));
        mvc.perform(post("/api/v1/rooms/"+a+"/walls/"+source.wall().id()+"/sharing").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
    }
}
