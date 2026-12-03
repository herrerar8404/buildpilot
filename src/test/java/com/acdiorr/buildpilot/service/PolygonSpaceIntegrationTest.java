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
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest @AutoConfigureMockMvc
class PolygonSpaceIntegrationTest {
    @Autowired ProjectService projects;@Autowired RoomService rooms;@Autowired PhysicalWallService walls;@Autowired HorizontalSurfaceService surfaces;
    @Autowired ConstructionElementService elements;@Autowired ElementMaterialService lines;@Autowired MaterialRepository catalog;@Autowired QuotationService quotes;
    @Autowired FloorPlanService plans;@Autowired MockMvc mvc;
    Long project,material;
    static BigDecimal d(String value){return new BigDecimal(value).setScale(2);}
    static PlanVertex p(String x,String y){return new PlanVertex(d(x),d(y));}
    List<PlanVertex> l(){return PolygonGeometryTest.l();}
    List<PlanVertex> rectangle(){return List.of(p("0","0"),p("4","0"),p("4","4"),p("0","4"));}
    @BeforeEach void setup(){project=projects.createProject(ProjectRequestDto.builder().projectName("BP008").clientName("Test").status(ProjectStatus.PENDING).build()).getId();material=catalog.save(Material.builder().name("BP008 "+project).materialType(MaterialType.OTHER).unitMeasure(UnitMeasure.UNIT).unitPrice(d("10")).build()).getId();}
    @AfterEach void cleanup(){projects.deleteProject(project);catalog.deleteById(material);}
    RoomRequestDto request(String name,List<PlanVertex> points){return RoomRequestDto.builder().name(name).geometryMode(GeometryMode.PHYSICAL_WALLS).shapeType(RoomShapeType.IRREGULAR).enclosure(Room.Enclosure.OPEN).contour(points).width(d("99")).length(d("99")).height(d("3")).positionX(d("0")).positionY(d("0")).build();}
    Long space(){return rooms.createRoom(project,request("Terraza L",l())).getId();}
    PhysicalWallRequestDto wall(int side,String length,PhysicalWallRequestDto.Opening... openings){return new PhysicalWallRequestDto("Tramo",side,d("0"),new BigDecimal(length),d("3"),d(".15"),PhysicalWall.StructuralRole.UNDETERMINED,List.of(openings));}
    Long component(PhysicalWallResponseDto wall,PhysicalWall.Component part){return wall.components().stream().filter(e->e.getWallComponent()==part).findFirst().orElseThrow().getId();}
    void assign(Long id,String rate){lines.createElementMaterial(id,material,ElementMaterialRequestDto.builder().requiredQuantity(d("999")).performancePerM2(d(rate)).wastePercentage(d("0")).build());}
    QuotationResponseDto quote(){return quotes.createQuotation(project,QuotationRequestDto.builder().laborCost(d("0")).indirectCost(d("0")).profitMargin(d("0")).build());}
    HorizontalSurfaceRequestDto floor(Long room,List<PlanVertex> outline,List<HorizontalSurfaceRequestDto.Hole> holes){return new HorizontalSurfaceRequestDto("Piso L",HorizontalSurface.Kind.FLOOR,d("0"),d("0"),d("4"),d("4"),d("0"),d(".1"),holes,List.of(new HorizontalSurfaceRequestDto.Attachment(null,room,HorizontalSurface.Component.TOP,d("0"),d("0"),d("4"),d("4"),outline)),outline);}
    void amount(String expected,BigDecimal actual){assertEquals(0,d(expected).compareTo(actual));}
    @Test void polygonSpaceReportsRealAreaEdgesAndIndependentOpennessWithoutImplicitElements(){
        Long id=space();var room=rooms.findById(id);amount("12",room.getArea());amount("16",room.getPerimeter());amount("4",room.getWidth());assertEquals(6,room.getSides().size());assertEquals(Room.Enclosure.OPEN,room.getEnclosure());assertEquals(0,room.getWallCount());assertTrue(elements.getByRoom(id).isEmpty());assertTrue(surfaces.list(project).isEmpty());
        var changed=request("Terraza L",l());changed.setEnclosure(Room.Enclosure.CLOSED);rooms.updateRoom(id,changed);assertEquals(0,rooms.findById(id).getWallCount());assertEquals(Room.Enclosure.CLOSED,plans.getFloorPlan(project).getRooms().get(0).getEnclosure());
    }
    @Test void sixthEdgeCanHaveMeasuredWallsAndRotatedInputOrderKeepsMaterialsIdsAndQuantities(){
        Long id=space();var wall=walls.create(id,wall(6,"4"));assign(component(wall,PhysicalWall.Component.BODY),"1");quote();
        var reordered=new ArrayList<>(l());Collections.rotate(reordered,3);Collections.reverse(reordered);rooms.updateRoom(id,request("Terraza L",reordered));
        assertEquals(wall.wall().id(),walls.list(id).get(0).wall().id());assertEquals(6,walls.list(id).get(0).wall().sideNumber());amount("120",quotes.getByProject(project).getMaterialCost());assertEquals(1,rooms.findById(id).getWallCount());
    }
    @Test void polygonFloorsAndFinishesUseTrueAreaAndHoleIntersectionsRatherThanBoundingBoxes(){
        Long id=space();var floor=surfaces.create(project,floor(id,l(),List.of(new HorizontalSurfaceRequestDto.Hole(null,"Vacío",d("1"),d("1"),d("1"),d("1")))));
        amount("11",floor.netArea());assertEquals(6,floor.contour().size());assertEquals(6,floor.attachments().get(0).contour().size());for(var component:floor.components())assign(component.getId(),"1");amount("220",quote().getMaterialCost());
        var reversed=new ArrayList<>(l());Collections.reverse(reversed);var attachment=floor.attachments().get(0);var hole=floor.holes().get(0);
        var edit=new HorizontalSurfaceRequestDto(floor.name(),floor.kind(),floor.x(),floor.y(),floor.width(),floor.length(),floor.elevation(),floor.thickness(),List.of(new HorizontalSurfaceRequestDto.Hole(hole.id(),hole.name(),hole.x(),hole.y(),hole.width(),hole.length())),List.of(new HorizontalSurfaceRequestDto.Attachment(attachment.id(),id,attachment.face(),attachment.x(),attachment.y(),attachment.width(),attachment.length(),reversed)),reversed);
        var updated=surfaces.update(project,floor.id(),edit,false);assertEquals(floor.components().stream().map(ConstructionElementResponseDto::getId).toList(),updated.components().stream().map(ConstructionElementResponseDto::getId).toList());amount("220",quotes.getByProject(project).getMaterialCost());
    }
    @Test void holesAndFinishPatchesCannotOccupyTheMissingCornerOfAnL(){
        Long id=space();assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.create(project,floor(id,l(),List.of(new HorizontalSurfaceRequestDto.Hole(null,"Fuera",d("3"),d("3"),d(".5"),d(".5"))))));
        var request=floor(id,l(),List.of());var bad=new HorizontalSurfaceRequestDto(request.name(),request.kind(),request.x(),request.y(),request.width(),request.length(),request.elevation(),request.thickness(),request.holes(),List.of(new HorizontalSurfaceRequestDto.Attachment(null,id,HorizontalSurface.Component.TOP,d("0"),d("0"),d("4"),d("4"))),l());
        assertThrows(HorizontalSurfaceConflictException.class,()->surfaces.create(project,bad));assertTrue(surfaces.list(project).isEmpty());
    }
    @Test void invalidContoursAndIncompatibleWallEditsRollbackInsteadOfDeletingBudgetedElements(){
        Long id=space();var wall=walls.create(id,wall(6,"4"));assign(component(wall,PhysicalWall.Component.BODY),"1");quote();
        var invalid=List.of(p("0","0"),p("4","4"),p("0","4"),p("4","0"));assertThrows(InvalidTemplateApplicationException.class,()->rooms.updateRoom(id,request("Inválido",invalid)));
        var smaller=List.of(p("0","0"),p("4","0"),p("4","2"),p("2","2"),p("2","3"),p("0","3"));assertThrows(PhysicalWallConflictException.class,()->rooms.updateRoom(id,request("Reducido",smaller)));
        amount("12",rooms.findById(id).getArea());assertEquals(wall.wall().id(),walls.list(id).get(0).wall().id());amount("120",quotes.getByProject(project).getMaterialCost());
    }
    @Test void roomContourChangesRejectInvalidExistingFloorRelationships(){
        var square=request("Cuadrado",null);square.setShapeType(RoomShapeType.RECTANGLE);square.setWidth(d("4"));square.setLength(d("4"));Long id=rooms.createRoom(project,square).getId();
        var s=surfaces.create(project,floor(id,List.of(),List.of()));assign(s.components().get(0).getId(),"1");quote();
        assertThrows(HorizontalSurfaceConflictException.class,()->rooms.updateRoom(id,request("L",l())));assertEquals(RoomShapeType.RECTANGLE,rooms.findById(id).getShapeType());amount("160",quotes.getByProject(project).getMaterialCost());
    }
    @Test void rectangleToPolygonRemapsTheBottomEdgeAndMirrorsOpeningCoordinatesWithoutLosingIdentity(){
        var square=request("Cuadrado",null);square.setShapeType(RoomShapeType.RECTANGLE);square.setWidth(d("4"));square.setLength(d("4"));Long id=rooms.createRoom(project,square).getId();
        var aperture=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d(".5"),d("0"),d("1"),d("1"));var wall=walls.create(id,wall(3,"4",aperture));assign(component(wall,PhysicalWall.Component.BODY),"1");quote();
        rooms.updateRoom(id,request("Polígono",rectangle()));var after=walls.list(id).get(0);assertEquals(wall.wall().id(),after.wall().id());assertEquals(wall.wall().openings().get(0).id(),after.wall().openings().get(0).id());amount("2.5",after.wall().openings().get(0).x());amount("110",quotes.getByProject(project).getMaterialCost());
    }
    @Test void sharedPolygonEdgesReverseOpeningViewsAndSurviveResponsibleRoomDeletion(){
        Long a=space();var bReq=request("Vecina",List.of(p("0","0"),p("2","0"),p("2","2"),p("0","2")));bReq.setPositionX(d("4"));Long b=rooms.createRoom(project,bReq).getId();
        var aperture=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d(".25"),d("0"),d(".5"),d("1"));var source=walls.create(a,wall(2,"2",aperture));assign(component(source,PhysicalWall.Component.BODY),"1");assign(component(source,PhysicalWall.Component.FACE_A),"2");assign(component(source,PhysicalWall.Component.FACE_B),"3");
        walls.share(a,source.wall().id(),new ShareWallRequestDto(b,d("0"),d("2"),4,d("0")));amount("1.25",walls.list(b).get(0).wall().openings().get(0).x());amount("330",quote().getMaterialCost());
        var openingId=source.wall().openings().get(0).id();rooms.deleteRoom(a);var surviving=walls.list(b).get(0);assertEquals(source.wall().id(),surviving.wall().id());assertEquals(openingId,surviving.wall().openings().get(0).id());amount("1.25",surviving.wall().openings().get(0).x());amount("220",quotes.getByProject(project).getMaterialCost());
    }
    @Test void diagonalWallsUseTheirActualEdgeDirectionAndLength(){
        Long id=rooms.createRoom(project,request("Triángulo",List.of(p("0","0"),p("3","0"),p("0","4")))).getId();var wall=walls.create(id,wall(2,"5"));amount("15",wall.netArea());amount("3",wall.wall().startX());amount("0",wall.wall().startY());amount("0",wall.wall().endX());amount("4",wall.wall().endY());
        assertThrows(InvalidTemplateApplicationException.class,()->walls.create(id,wall(4,"1")));
    }
    @Test void sharedDiagonalCanBeEditedFromTheReversedRoomWithoutMovingOpenings(){
        Long a=rooms.createRoom(project,request("Triángulo A",List.of(p("0","0"),p("3","0"),p("0","4")))).getId();
        Long b=rooms.createRoom(project,request("Triángulo B",List.of(p("3","0"),p("3","4"),p("0","4")))).getId();
        var opening=new PhysicalWallRequestDto.Opening(null,RoomOpening.OpeningType.WINDOW,d(".5"),d("0"),d("1"),d("1"));
        var source=walls.create(a,wall(2,"5",opening));
        walls.share(a,source.wall().id(),new ShareWallRequestDto(b,d("0"),d("5"),1,d("0")));
        var target=walls.list(b).get(0);amount("3.5",target.wall().openings().get(0).x());
        var o=target.wall().openings().get(0);
        var edit=wall(1,"5",new PhysicalWallRequestDto.Opening(o.id(),o.type(),o.x(),o.y(),o.width(),o.height()));
        walls.update(b,source.wall().id(),edit);
        var owner=walls.list(a).get(0);amount(".5",owner.wall().openings().get(0).x());
        assertEquals(o.id(),owner.wall().openings().get(0).id());amount("14",owner.netArea());
    }
    @Test void malformedPolygonHttpRequestsAreRejectedAndLegacyShapesAreNotReinterpreted() throws Exception {
        mvc.perform(post("/api/v1/projects/"+project+"/rooms").contentType("application/json").content("{\"name\":\"L\",\"shapeType\":\"IRREGULAR\",\"width\":4,\"length\":4,\"height\":3,\"contour\":[{\"x\":0,\"y\":0},{\"x\":1,\"y\":1}]}" )).andExpect(status().isBadRequest());
        var old=request("Anterior",null);old.setGeometryMode(GeometryMode.LEGACY);old.setShapeType(RoomShapeType.OPEN_AREA);old.setWallCount(2);Long id=rooms.createRoom(project,old).getId();assertEquals(RoomShapeType.OPEN_AREA,rooms.findById(id).getShapeType());assertNull(rooms.findById(id).getArea());assertEquals(Room.Enclosure.OPEN,rooms.findById(id).getEnclosure());
        Long physical=space();mvc.perform(get("/api/v1/rooms/"+physical)).andExpect(status().isOk()).andExpect(jsonPath("$.area").value(12)).andExpect(jsonPath("$.sides.length()").value(6));
    }
}
