package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.QuotationValidationException;
import com.acdiorr.buildpilot.operations.EstimateOperationsService;
import static com.acdiorr.buildpilot.operations.EstimateOperationsService.*;
import com.acdiorr.buildpilot.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest @Transactional
class ManualOperationsIntegrationTest {
 @Autowired ProjectService projects; @Autowired RoomService rooms; @Autowired PhysicalWallService walls;
 @Autowired ElementMaterialService materials; @Autowired MaterialRepository catalog; @Autowired ConstructionElementRepository elements;
 @Autowired EstimateOperationsService operations; @Autowired QuotationService quotes; @Autowired ProjectRepository projectRepository;
 @Autowired jakarta.persistence.EntityManager em;
 Long project,room,wall,body,face,material;
 static BigDecimal d(String s){return new BigDecimal(s);}
 PhysicalWallRequestDto wall(String length){return new PhysicalWallRequestDto("Muro",1,BigDecimal.ZERO,d(length),d("3"),d(".15"),PhysicalWall.StructuralRole.UNDETERMINED,List.of());}
 @BeforeEach void setup(){
  project=projects.createProject(ProjectRequestDto.builder().projectName("Manual "+UUID.randomUUID()).clientName("Prueba").status(ProjectStatus.PENDING).build()).getId();
  room=rooms.createRoom(project,RoomRequestDto.builder().name("Sala").width(d("4")).length(d("5")).height(d("3")).positionX(BigDecimal.ZERO).positionY(BigDecimal.ZERO).build()).getId();
  var w=walls.create(room,wall("4"));wall=w.wall().id();
  body=w.components().stream().filter(e->e.getWallComponent()==PhysicalWall.Component.BODY).findFirst().orElseThrow().getId();
  face=w.components().stream().filter(e->e.getWallComponent()==PhysicalWall.Component.FACE_A).findFirst().orElseThrow().getId();
  material=catalog.saveAndFlush(Material.builder().name("Material "+UUID.randomUUID()).materialType(MaterialType.OTHER).unitMeasure(UnitMeasure.UNIT).unitPrice(d("10")).build()).getId();
 }
 ElementMaterialRequestDto manual(String quantity){return ElementMaterialRequestDto.builder().requiredQuantity(d(quantity)).performancePerM2(d("2"))
  .quantityMode(ElementMaterial.QuantityMode.MANUAL).quantityProvenance("Medición en obra").unitPriceOverride(d("7")).build();}
 @Test void preservesManualQuantityAndPriceWhenGeometryChangesAndOnlyAutoFollowsArea(){
  Long m=materials.createElementMaterial(body,material,manual("5")).getId();
  Long a=materials.createElementMaterial(face,material,ElementMaterialRequestDto.builder().requiredQuantity(d("1")).performancePerM2(d("2")).quantityMode(ElementMaterial.QuantityMode.AUTO).build()).getId();
  walls.update(room,wall,wall("3"));walls.reestimate(room);
  assertEquals(d("5.0000"),materials.getById(m).getRequiredQuantity().setScale(4));assertEquals(d("35.00"),materials.getById(m).getCalculatedCost());
  assertEquals(ElementMaterial.QuantityMode.MANUAL,materials.getById(m).getQuantityMode());
  assertEquals(d("18.0000"),materials.getById(a).getRequiredQuantity());assertEquals(d("180.00"),materials.getById(a).getCalculatedCost());
 }
 @Test void previewsPreservationAndRequiresExplicitReplacementWithFreshToken(){
  Long id=materials.createElementMaterial(body,material,manual("5")).getId();em.flush();
  var keep=new RepriceRequest(List.of(id),false,false,null);
  var preview=operations.repricePreview(project,keep);assertEquals(d("5.0000"),preview.changes().get(0).newQuantity().setScale(4));assertFalse(preview.warnings().isEmpty());
  assertThrows(QuotationValidationException.class,()->operations.reprice(project,keep));
  var replace=new RepriceRequest(List.of(id),true,true,null);var p=operations.repricePreview(project,replace);
  assertEquals(d("24.0000"),p.changes().get(0).newQuantity());assertEquals(d("240.00"),p.changes().get(0).newCost());
  operations.reprice(project,new RepriceRequest(List.of(id),true,true,p.token()));
  assertEquals(ElementMaterial.QuantityMode.AUTO,materials.getById(id).getQuantityMode());assertNull(materials.getById(id).getUnitPriceOverride());
 }
 @Test void rejectsStaleDeletionAndExplainsWholeWallEffects(){
  Long id=materials.createElementMaterial(body,material,manual("5")).getId();em.flush();
  var p=operations.deletePreview(project,new DeleteRequest(Target.WALL,wall,null));assertEquals(3,p.elementIds().size());assertEquals(1,p.rooms().size());assertFalse(p.effects().isEmpty());
  materials.updateElementMaterial(id,manual("6"));em.flush();
  assertThrows(QuotationValidationException.class,()->operations.delete(project,new DeleteRequest(Target.WALL,wall,p.token())));
  assertTrue(elements.existsById(body));
 }
 @Test void deletesOnlyTheConfirmedMaterialWithoutInventingStructuralLoadInputs(){
  Long id=materials.createElementMaterial(body,material,manual("5")).getId();em.flush();
  long epoch=projectRepository.findById(project).orElseThrow().getStructuralEpoch();
  var request=manual("5");request.setUnitPriceOverride(d("8"));materials.updateElementMaterial(id,request);
  assertEquals(epoch,projectRepository.findById(project).orElseThrow().getStructuralEpoch());
  em.flush();var p=operations.deletePreview(project,new DeleteRequest(Target.MATERIAL,id,null));
  operations.delete(project,new DeleteRequest(Target.MATERIAL,id,p.token()));
  assertTrue(materials.getByConstructionElement(body).isEmpty());assertTrue(elements.existsById(body));
  assertEquals(epoch,projectRepository.findById(project).orElseThrow().getStructuralEpoch());
 }
 @Test void requiresManualProvenanceAndBlocksForeignSelections(){
  var request=manual("5");request.setQuantityProvenance("");
  assertThrows(QuotationValidationException.class,()->materials.createElementMaterial(body,material,request));
  Long id=materials.createElementMaterial(body,material,manual("5")).getId();
  assertThrows(QuotationValidationException.class,()->operations.repricePreview(project+999,new RepriceRequest(List.of(id),false,false,null)));
 }
}
