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
class HorizontalSurfaceIntegrationTest {
    @Autowired ProjectService projects; @Autowired RoomService rooms; @Autowired ProjectLevelService levels;
    @Autowired HorizontalSurfaceService surfaces; @Autowired ConstructionElementService elements;
    @Autowired ElementMaterialService materials; @Autowired MaterialRepository catalog; @Autowired ConstructionElementRepository elementRepository;
    @Autowired QuotationService quotes; @Autowired QuotationPdfService pdf; @Autowired FloorPlanService plans;
    @Autowired RoomEstimationService legacy; @Autowired MockMvc mvc;
    Long project,material,a,upper,u1,u2;
    static BigDecimal d(String x){return new BigDecimal(x).setScale(2);}
    @BeforeEach void setup(){
        project=projects.createProject(ProjectRequestDto.builder().projectName("BP007").clientName("Test").status(ProjectStatus.PENDING).build()).getId();
        material=catalog.save(Material.builder().name("BP007 "+project).materialType(MaterialType.OTHER).unitMeasure(UnitMeasure.UNIT).unitPrice(d("10")).build()).getId();
        a=rooms.createRoom(project,room("Abajo","0","0","4","4")).getId();
    }
    @AfterEach void cleanup(){projects.deleteProject(project);catalog.deleteById(material);}
    RoomRequestDto room(String name,String x,String y,String width,String length){return RoomRequestDto.builder().name(name).width(d(width)).length(d(length)).height(d("3"))
        .positionX(d(x)).positionY(d(y)).shapeType(RoomShapeType.RECTANGLE).build();}
    void twoLevels(){
        upper=levels.create(project,new ProjectLevelRequestDto("Alta",d("3.2"),d("3"))).id();
        var one=room("Arriba izquierda","0","0","2","4");one.setLevelId(upper);u1=rooms.createRoom(project,one).getId();
        var two=room("Arriba derecha","2","0","2","4");two.setLevelId(upper);u2=rooms.createRoom(project,two).getId();
    }
    HorizontalSurfaceRequestDto.Attachment link(Long id,Long room,HorizontalSurface.Component face,String x,String y,String width,String length){return new HorizontalSurfaceRequestDto.Attachment(id,room,face,d(x),d(y),d(width),d(length));}
    HorizontalSurfaceRequestDto.Attachment bottom(){return link(null,a,HorizontalSurface.Component.BOTTOM,"0","0","4","4");}
    HorizontalSurfaceRequestDto.Attachment top(){return link(null,a,HorizontalSurface.Component.TOP,"0","0","4","4");}
    HorizontalSurfaceRequestDto.Hole hole(Long id,String x,String y,String width,String length){return new HorizontalSurfaceRequestDto.Hole(id,"Escalera",d(x),d(y),d(width),d(length));}
    HorizontalSurfaceRequestDto request(HorizontalSurface.Kind kind,String elevation,String thickness,List<HorizontalSurfaceRequestDto.Hole> holes,List<HorizontalSurfaceRequestDto.Attachment> links){
        return new HorizontalSurfaceRequestDto("Superficie",kind,d("0"),d("0"),d("4"),d("4"),d(elevation),d(thickness),holes,links);
    }
    HorizontalSurfaceRequestDto copy(HorizontalSurfaceResponseDto s){
        return new HorizontalSurfaceRequestDto(s.name(),s.kind(),s.x(),s.y(),s.width(),s.length(),s.elevation(),s.thickness(),
            s.holes().stream().map(h -> new HorizontalSurfaceRequestDto.Hole(h.id(),h.name(),h.x(),h.y(),h.width(),h.length())).toList(),
            s.attachments().stream().map(l -> new HorizontalSurfaceRequestDto.Attachment(l.id(),l.roomId(),l.face(),l.x(),l.y(),l.width(),l.length())).toList());
    }
    HorizontalSurfaceResponseDto slab(){twoLevels();return surfaces.create(project,request(HorizontalSurface.Kind.INTERFLOOR,"3.2",".2",List.of(hole(null,"1","1","2","1")),List.of(bottom(),
        link(null,u1,HorizontalSurface.Component.TOP,"0","0","2","4"),link(null,u2,HorizontalSurface.Component.TOP,"2","0","2","4"))));}
    Long body(HorizontalSurfaceResponseDto s){return s.components().stream().filter(c -> c.getSurfaceComponent()==HorizontalSurface.Component.BODY).findFirst().orElseThrow().getId();}
    Long finish(HorizontalSurfaceResponseDto s,Long room){return s.components().stream().filter(c -> c.getSurfaceAttachmentId()!=null && c.getRoomId().equals(room)).findFirst().orElseThrow().getId();}
    void assign(Long component,String rate){materials.createElementMaterial(component,material,ElementMaterialRequestDto.builder().requiredQuantity(d("999")).performancePerM2(d(rate)).wastePercentage(d("0")).build());}
    void recipe(HorizontalSurfaceResponseDto s){assign(body(s),"10");assign(finish(s,a),"2");assign(finish(s,u1),"3");assign(finish(s,u2),"4");}
    QuotationResponseDto quote(){return quotes.createQuotation(project,QuotationRequestDto.builder().laborCost(d("0")).indirectCost(d("0")).profitMargin(d("0")).build());}
    BigDecimal subtotal(QuotationResponseDto q,Long room){return q.getRooms().stream().filter(r -> r.id().equals(room)).findFirst().orElseThrow().materialCost();}
    void amount(String expected,BigDecimal value){assertEquals(0,d(expected).compareTo(value));}

    @Test void floorAndRoofAreIndependentAndNothingIsCreatedImplicitly(){
        assertTrue(surfaces.list(project).isEmpty());assertTrue(elements.getByRoom(a).isEmpty());
        var floor=surfaces.create(project,request(HorizontalSurface.Kind.FLOOR,"0",".1",List.of(),List.of(top())));
        assertEquals(2,floor.components().size());assertEquals(1,surfaces.list(project).size());assertEquals(0,rooms.findById(a).getWallCount());
        var roof=surfaces.create(project,request(HorizontalSurface.Kind.ROOF,"3.2",".2",List.of(),List.of(bottom())));
        assertEquals(2,roof.components().size());assertEquals(2,plans.getFloorPlan(project).getSurfaces().size());
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.create(project,copy(floor)));
    }
    @Test void oneBodyAcrossNonmatchingPartitionsAndBothFacesReconcileWithQuotationAndPdf(){
        var s=slab();recipe(s);amount("14",s.netArea());amount("2.8",s.geometricVolume());assertEquals(4,s.components().size());
        amount("7",s.attachments().stream().filter(l -> l.roomId().equals(u1)).findFirst().orElseThrow().netArea());
        var q=quote();amount("1680",subtotal(q,a));amount("210",subtotal(q,u1));amount("280",subtotal(q,u2));amount("2170",q.getMaterialCost());
        amount("2170",q.getRooms().stream().map(QuotationRoomDto::materialCost).reduce(BigDecimal.ZERO,BigDecimal::add));
        assertTrue(pdf.generateQuotationPdf(project).length>100);assertEquals(a,s.ownerRoomId());
    }
    @Test void holeEditsKeepIdsAndRecipesAndRecomputeOnlyApplicableAreasWithoutDrift(){
        var s=slab();recipe(s);quote();var old=copy(s);
        var changed=new HorizontalSurfaceRequestDto(old.name(),old.kind(),old.x(),old.y(),old.width(),old.length(),old.elevation(),old.thickness(),List.of(hole(s.holes().get(0).id(),"1","1","1","1")),old.attachments());
        var updated=surfaces.update(project,s.id(),changed,false);amount("15",updated.netArea());
        assertEquals(s.holes().get(0).id(),updated.holes().get(0).id());assertEquals(s.components().stream().map(ConstructionElementResponseDto::getId).toList(),updated.components().stream().map(ConstructionElementResponseDto::getId).toList());
        amount("150",materials.getByConstructionElement(body(updated)).get(0).getFinalQuantity());
        amount("7",updated.attachments().stream().filter(l -> l.roomId().equals(u1)).findFirst().orElseThrow().netArea());
        amount("8",updated.attachments().stream().filter(l -> l.roomId().equals(u2)).findFirst().orElseThrow().netArea());
        amount("2330",quotes.getByProject(project).getMaterialCost());
        surfaces.update(project,s.id(),changed,false);amount("2330",quotes.getByProject(project).getMaterialCost());
    }
    @Test void invalidHolesAndOverlappingFinishesRollbackGeometryQuantitiesAndQuotes(){
        var s=slab();recipe(s);quote();var old=copy(s);
        var outside=new HorizontalSurfaceRequestDto(old.name(),old.kind(),old.x(),old.y(),old.width(),old.length(),old.elevation(),old.thickness(),List.of(hole(old.holes().get(0).id(),"3","1","2","1")),old.attachments());
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.update(project,s.id(),outside,false));
        var duplicate=new ArrayList<>(old.attachments());duplicate.add(link(null,u1,HorizontalSurface.Component.TOP,"0","0","2","4"));
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.update(project,s.id(),new HorizontalSurfaceRequestDto(old.name(),old.kind(),old.x(),old.y(),old.width(),old.length(),old.elevation(),old.thickness(),old.holes(),duplicate),false));
        amount("14",surfaces.get(project,s.id()).netArea());amount("2170",quotes.getByProject(project).getMaterialCost());
        assertEquals(1,surfaces.get(project,s.id()).holes().size());assertEquals(3,surfaces.get(project,s.id()).attachments().size());
    }
    @Test void roomMovesAndLevelElevationChangesCannotBreakExistingLinks(){
        var s=slab();
        assertThrows(HorizontalSurfaceConflictException.class,()->rooms.updateRoom(a,room("Abajo","1","0","4","4")));
        amount("0",rooms.findById(a).getPositionX());
        assertThrows(HorizontalSurfaceConflictException.class,()->levels.update(project,upper,new ProjectLevelRequestDto("Alta",d("3.3"),d("3"))));
        amount("3.2",levels.get(project,upper).elevation());assertEquals(3,surfaces.get(project,s.id()).attachments().size());
    }
    @Test void unlinkingOwnerTransfersWholeBodyAndDoesNotDeleteOtherRoomsFinishes(){
        var s=slab();recipe(s);quote();Long ownerLink=s.attachments().stream().filter(l -> l.roomId().equals(a)).findFirst().orElseThrow().id();
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.unlink(project,s.id(),ownerLink,false));
        surfaces.unlink(project,s.id(),ownerLink,true);var surviving=surfaces.get(project,s.id());
        assertEquals(u1,surviving.ownerRoomId());assertEquals(body(s),body(surviving));assertEquals(2,surviving.attachments().size());amount("14",surviving.netArea());
        amount("1610",subtotal(quotes.getByProject(project),u1));amount("280",subtotal(quotes.getByProject(project),u2));amount("1890",quotes.getByProject(project).getMaterialCost());
    }
    @Test void roomDeletionPreservesSurfaceAndCommonMaterialIdentityUntilItsLastRelationIsGone(){
        var s=slab();recipe(s);quote();Long line=materials.getByConstructionElement(body(s)).get(0).getId();rooms.deleteRoom(a);
        var surviving=surfaces.get(project,s.id());assertEquals(u1,surviving.ownerRoomId());assertEquals(line,materials.getByConstructionElement(body(surviving)).get(0).getId());
        assertEquals(s.holes().get(0).id(),surviving.holes().get(0).id());amount("1890",quotes.getByProject(project).getMaterialCost());
        rooms.deleteRoom(u1);assertEquals(u2,surfaces.get(project,s.id()).ownerRoomId());amount("1680",quotes.getByProject(project).getMaterialCost());
        rooms.deleteRoom(u2);assertTrue(surfaces.list(project).isEmpty());amount("0",quotes.getByProject(project).getMaterialCost());
    }
    @Test void levelDeletionRetainsAnInterfloorStillUsedByTheOtherLevel(){
        var s=slab();recipe(s);quote();levels.delete(project,upper,true);
        var surviving=surfaces.get(project,s.id());assertEquals(a,surviving.ownerRoomId());assertEquals(1,surviving.attachments().size());amount("1680",quotes.getByProject(project).getMaterialCost());
    }
    @Test void deleteAndLastUnlinkRequireConfirmationAndComponentCrudCannotBypassGeometry(){
        var s=surfaces.create(project,request(HorizontalSurface.Kind.FLOOR,"0",".1",List.of(),List.of(top())));assign(body(s),"1");
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.delete(project,s.id(),false));
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.unlink(project,s.id(),s.attachments().get(0).id(),false));
        assertThrows(InvalidTemplateApplicationException.class,()->elements.deleteConstructionElement(body(s)));
        assertThrows(InvalidTemplateApplicationException.class,()->elements.updateConstructionElement(body(s),ConstructionElementRequestDto.builder().name("Manual").elementType(ElementType.FLOOR).build()));
        assertThrows(InvalidTemplateApplicationException.class,()->materials.createElementMaterial(finish(s,a),material,ElementMaterialRequestDto.builder().requiredQuantity(d("4")).build()));
        surfaces.unlink(project,s.id(),s.attachments().get(0).id(),true);assertTrue(surfaces.list(project).isEmpty());
    }
    @Test void existingLegacyAndManualHorizontalElementsArePreservedAndBlockAmbiguousAdoption(){
        var old=room("Anterior","8","0","4","4");old.setGeometryMode(GeometryMode.LEGACY);old.setWallCount(4);Long legacyId=rooms.createRoom(project,old).getId();
        var estimate=new RoomEstimationRequestDto();estimate.setOpenings(List.of());legacy.estimate(legacyId,estimate);
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.create(project,request(HorizontalSurface.Kind.FLOOR,"0",".1",List.of(),List.of(link(null,legacyId,HorizontalSurface.Component.TOP,"8","0","4","4")))));
        assertEquals(6,elements.getByRoom(legacyId).size());
        // Simulate a pre-BP007 manual physical-room floor without changing or converting it.
        var manual=elementRepository.save(ConstructionElement.builder().name("Piso manual anterior").room(Room.builder().id(a).build()).elementType(ElementType.FLOOR).unitMeasure(UnitMeasure.M2).quantity(d("16")).build());
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.create(project,request(HorizontalSurface.Kind.FLOOR,"0",".1",List.of(),List.of(top()))));
        assertEquals(manual.getId(),elements.getByRoom(a).get(0).getId());
    }
    @Test void metadataPreservesCostsAndExplicitReestimationUsesCurrentCatalogPrices(){
        var s=surfaces.create(project,request(HorizontalSurface.Kind.FLOOR,"0",".1",List.of(),List.of(top())));assign(body(s),"1");quote();
        var m=catalog.findById(material).orElseThrow();m.setUnitPrice(d("100"));catalog.save(m);var old=copy(s);
        surfaces.update(project,s.id(),new HorizontalSurfaceRequestDto("Piso renombrado",old.kind(),old.x(),old.y(),old.width(),old.length(),old.elevation(),d(".2"),old.holes(),old.attachments()),false);
        amount("160",quotes.getByProject(project).getMaterialCost());surfaces.reestimate(project,s.id());amount("1600",quotes.getByProject(project).getMaterialCost());
    }
    @Test void concurrentDuplicateBodiesAreRejectedAndHttpValidatesSurfacePayloads() throws Exception {
        var request=request(HorizontalSurface.Kind.FLOOR,"0",".1",List.of(),List.of(top()));var executor=Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> action=()->{try{surfaces.create(project,request);return true;}catch(HorizontalSurfaceConflictException ex){return false;}};
            int success=0;for(var future:executor.invokeAll(List.of(action,action)))if(future.get(10,TimeUnit.SECONDS))success++;
            assertEquals(1,success);assertEquals(1,surfaces.list(project).size());
        } finally {executor.shutdownNow();}
        mvc.perform(post("/api/v1/projects/"+project+"/surfaces").contentType("application/json").content("{}" )).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/projects/"+project+"/surfaces")).andExpect(status().isOk()).andExpect(jsonPath("$[0].ownerRoomId").value(a));
    }
}
