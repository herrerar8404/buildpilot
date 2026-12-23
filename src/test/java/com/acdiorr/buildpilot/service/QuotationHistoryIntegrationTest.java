package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.history.QuotationHistoryService;
import static com.acdiorr.buildpilot.history.QuotationHistoryService.*;
import com.acdiorr.buildpilot.repository.*;
import com.acdiorr.buildpilot.exception.QuotationValidationException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest @Transactional
class QuotationHistoryIntegrationTest {
 @Autowired QuotationHistoryService history; @Autowired ProjectService projects; @Autowired RoomService rooms;
 @Autowired ConstructionElementService elements; @Autowired ElementMaterialService materials; @Autowired QuotationService quotes;
 @Autowired MaterialRepository catalog; @Autowired ConstructionElementRepository elementRepository; @Autowired JdbcTemplate sql;
 @Autowired jakarta.persistence.EntityManager em;
 @Autowired ProjectLevelService levels; @Autowired PhysicalWallService walls; @Autowired StructuralRevisionService revisions;
 @Autowired PreliminaryLayoutService layouts; @Autowired PreliminaryLayoutSelectionService selections;
 @Autowired PreliminaryStructuralEstimateService estimates; @Autowired QuotationStructuralEstimateService structuralQuotes;
 Long project,room,element,material,line;
 static BigDecimal d(String s){return new BigDecimal(s);}
 QuotationCoverage.Scope scope(String area){return new QuotationCoverage.Scope("Solo trabajo",List.of(new QuotationCoverage.Entry(element,QuotationCoverage.Disposition.INCLUDED,null,d(area),true,new QuotationCoverage.Resource(false,null,null,null),new QuotationCoverage.Resource(false,null,null,null))));}
 ElementMaterialRequestDto input(String qty){return ElementMaterialRequestDto.builder().requiredQuantity(d(qty)).quantityMode(ElementMaterial.QuantityMode.MANUAL).quantityProvenance("Medición de prueba").build();}
 @BeforeEach void setup(){
  var owner=history.owner();history.saveOwner(new OwnerInput("Propietario identificado de prueba",owner.revision()));
  project=projects.createProject(ProjectRequestDto.builder().projectName("Historial "+UUID.randomUUID()).clientName("Prueba").status(ProjectStatus.PENDING).build()).getId();
  room=rooms.createRoom(project,RoomRequestDto.builder().name("Sala").width(d("4")).length(d("5")).height(d("3")).build()).getId();
  element=elements.createConstructionElement(room,ConstructionElementRequestDto.builder().name("Trabajo manual").elementType(ElementType.OTHER).quantity(d("12")).calculatedArea(d("12")).unitMeasure(UnitMeasure.M2).build()).getId();
  material=catalog.saveAndFlush(Material.builder().name("Material "+UUID.randomUUID()).materialType(MaterialType.OTHER).unitMeasure(UnitMeasure.UNIT).unitPrice(d("10")).build()).getId();
  line=materials.createElementMaterial(element,material,input("2")).getId();em.flush();em.clear();
  quotes.createQuotation(project,QuotationRequestDto.builder().laborCost(BigDecimal.ZERO).indirectCost(BigDecimal.ZERO).profitMargin(BigDecimal.ZERO).coverageScope(scope("12")).build());
 }
 Version save(String note){var p=history.preview(project);return history.save(project,new Save(note,p.expectedNumber(),p.token()));}
 @Test void freezesAuthorPricesCoverageAndOriginalPdfAndComparesChangedParties() throws Exception {
  var v=save("Primera emisión");byte[] pdf=history.download(project,1);
  assertEquals(1,v.number());assertTrue(v.snapshot().quotation().getCoverage().complete());assertEquals(d("20.00"),v.snapshot().quotation().getTotalCost());
  assertEquals(d("10.00"),v.snapshot().materials().get(0).estimatedPrice().setScale(2));
  try(var doc=new com.itextpdf.kernel.pdf.PdfDocument(new com.itextpdf.kernel.pdf.PdfReader(new java.io.ByteArrayInputStream(pdf)))){
   String text=com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor.getTextFromPage(doc.getPage(1));assertTrue(text.contains("Cotización comercial v1"));assertTrue(text.contains("Propietario identificado de prueba"));
  }
  var m=catalog.findById(material).orElseThrow();m.setUnitPrice(d("999"));catalog.saveAndFlush(m);
  var request=input("3");request.setUnitPriceOverride(d("7"));materials.updateElementMaterial(line,request);
  var o=history.owner();history.saveOwner(new OwnerInput("Nombre actualizado",o.revision()));
  var second=save("Ajuste explícito");assertEquals(2,second.number());assertEquals(d("21.00"),second.snapshot().quotation().getTotalCost());
  assertEquals("Propietario identificado de prueba",history.get(project,1).authorName());assertArrayEquals(pdf,history.download(project,1));
  assertTrue(history.compare(project,1,2).stream().anyMatch(c->c.field().equals("Total")));assertTrue(history.compare(project,1,2).stream().anyMatch(c->c.field().contains("Cantidad")));
 }
 @Test void rejectsStaleDraftOrHistoryAndKeepsVersionsImmutableAtDatabaseLevel(){
  var p=history.preview(project);materials.updateElementMaterial(line,input("3"));
  assertThrows(QuotationValidationException.class,()->history.save(project,new Save("Obsoleto",0,p.token())));assertTrue(history.list(project).isEmpty());
  var v=save("Correcto");
  sql.execute((ConnectionCallback<Void>)c->{
   for(String statement:List.of("update quotation_versions set note='changed' where id="+v.id(),"delete from quotation_versions where id="+v.id())){
    var point=c.setSavepoint();assertThrows(java.sql.SQLException.class,()->c.createStatement().execute(statement));c.rollback(point);
   }return null;
  });
  assertEquals("Correcto",history.get(project,1).note());
  assertThrows(QuotationValidationException.class,()->projects.deleteProject(project));
 }
 @Test void restoresOldCostsWithoutOverwritingCurrentGeometryOrNewElements(){
  var v=save("Base");
  elements.updateConstructionElement(element,ConstructionElementRequestDto.builder().name("Trabajo manual").elementType(ElementType.OTHER).quantity(d("15")).calculatedArea(d("15")).unitMeasure(UnitMeasure.M2).build());
  materials.updateElementMaterial(line,input("5"));
  Long extra=elements.createConstructionElement(room,ConstructionElementRequestDto.builder().name("Nuevo trabajo").elementType(ElementType.OTHER).quantity(d("1")).unitMeasure(UnitMeasure.UNIT).build()).getId();em.flush();em.clear();
  var p=history.restorePreview(project,1);assertFalse(p.differences().isEmpty());
  assertFalse(p.differences().stream().anyMatch(c->c.field().equals("Elemento #"+element+" / Cantidad")));
  assertFalse(p.differences().stream().anyMatch(c->c.field().startsWith("Elemento #"+extra+" / ")&&c.change().equals("Eliminado")));
  var restored=history.restore(project,1,new Restore("Usar propuesta anterior con geometría actual",p.token()));
  assertEquals(d("15.0000"),elements.getById(element).getCalculatedArea().setScale(4));assertTrue(elementRepository.existsById(extra));
  assertEquals(d("20.00"),restored.getMaterialCost());assertFalse(restored.getCoverage().complete());assertEquals(v.id(),restored.getBasisVersionId());
  assertEquals(d("12.0000"),history.get(project,1).snapshot().quotation().getCoverageInventory().get(0).elements().get(0).quantity().setScale(4));
 }
 @Test void reconfirmingScopeCannotHideAnAutomaticQuantityFromOldGeometry(){
  materials.updateElementMaterial(line,ElementMaterialRequestDto.builder().requiredQuantity(d("1")).quantityMode(ElementMaterial.QuantityMode.AUTO).performancePerM2(d("2")).build());
  save("Automática");elements.updateConstructionElement(element,ConstructionElementRequestDto.builder().name("Trabajo manual").elementType(ElementType.OTHER).quantity(d("15")).calculatedArea(d("15")).unitMeasure(UnitMeasure.M2).build());
  var p=history.restorePreview(project,1);var q=history.restore(project,1,new Restore("Revisar cantidades",p.token()));
  q=quotes.updateQuotation(q.getId(),QuotationRequestDto.builder().laborCost(BigDecimal.ZERO).indirectCost(BigDecimal.ZERO).profitMargin(BigDecimal.ZERO).coverageScope(scope("15")).build());
  assertTrue(q.getCoverage().items().stream().flatMap(i->i.pending().stream()).anyMatch(i->i.contains("Reestima")));
  var review=history.preview(project);history.resolve(project,new Restore("Revisión explícita del borrador",review.token()));
  assertFalse(quotes.getByProject(project).getCoverage().complete());
 }
 @Test void missingCatalogMaterialsKeepRestorationPendingAndArchivedPdfReadable(){
  var v=save("Material que después se retira");byte[] bytes=history.download(project,1);
  materials.deleteElementMaterial(line);em.flush();catalog.deleteById(material);catalog.flush();em.clear();
  var p=history.restorePreview(project,1);var q=history.restore(project,1,new Restore("Revisar disponibilidad",p.token()));
  assertFalse(q.getCoverage().complete());assertTrue(q.getBasisWarnings().stream().anyMatch(w->w.contains("Falta material")));
  var review=history.preview(project);assertThrows(QuotationValidationException.class,()->history.resolve(project,new Restore("Aún sin resolver",review.token())));
  assertArrayEquals(bytes,history.download(project,1));assertEquals(v.id(),history.get(project,1).id());
 }
 @Test void comparisonExposesChangedQuantitiesAndTariffsEvenWhenTotalIsUnchanged(){
  save("Inicial");var r=input("4");r.setUnitPriceOverride(d("5"));materials.updateElementMaterial(line,r);save("Mismo importe, otra composición");
  var differences=history.compare(project,1,2);
  assertFalse(differences.stream().anyMatch(c->c.field().equals("Total")));
  assertTrue(differences.stream().anyMatch(c->c.field().contains("Tarifa")));
  assertTrue(differences.stream().anyMatch(c->c.field().contains("Cantidad")));
 }
 @Test void comparesEqualValueStructuralOverlapAndKeepsIssuedPdfUnchanged(){
  project=projects.createProject(ProjectRequestDto.builder().projectName("Conciliación histórica "+UUID.randomUUID())
      .clientName("Prueba").status(ProjectStatus.PENDING).landWidth(d("20")).landLength(d("20")).build()).getId();
  Long ground=levels.list(project).get(0).id();
  Long upper=levels.create(project,new ProjectLevelRequestDto("Alta",d("3"),d("3"))).id();
  for(var floor:List.of(ground,upper)){
   var roomId=rooms.createRoom(project,RoomRequestDto.builder().name(floor.equals(ground)?"Sala":"Estudio")
       .levelId(floor).positionX(d("0")).positionY(d("0")).width(d("4")).length(d("4")).height(d("3")).build()).getId();
   walls.create(roomId,new PhysicalWallRequestDto("Muro",1,d("0"),d("4"),d("3"),d("0.15"),
       com.acdiorr.buildpilot.entity.PhysicalWall.StructuralRole.UNDETERMINED,List.of()));
  }
  em.flush();em.clear();
  var revision=revisions.create(project,new StructuralRevisionRequest(0L,"Local",StructuralRevisionRequest.SystemType.RC1,
      2,"Casa","Sitio",null,null,List.of(),List.of())).id();
  var rule=layouts.preview(project,revision,List.of()).rule();
  var selected=selections.save(project,revision,new PreliminaryLayoutSelectionService.Request(PreliminaryLayoutService.Direction.X,rule,List.of()));
  var estimate=estimates.create(project,revision,selected.id(),new PreliminaryStructuralEstimateService.Request(null,
      new PreliminaryStructuralEstimateService.Rate(d("125.25"),"Proveedor")));
  quotes.createQuotation(project,QuotationRequestDto.builder().laborCost(d("900")).indirectCost(BigDecimal.ZERO).profitMargin(BigDecimal.ZERO).build());
  var candidate=structuralQuotes.candidate(project,estimate.id(),quotes.getByProject(project));
  var first=structuralQuotes.change(project,new QuotationStructuralEstimateService.Change(estimate.id(),null,true,candidate.basis(),List.of(),List.of(0)),quotes::getByProject);
  assertEquals(0,d("1401").compareTo(first.getStructuralEstimate().planningTotal()));
  var v1=save("Cubierto en sala");byte[] original=history.download(project,1);
  var next=structuralQuotes.candidate(project,estimate.id(),quotes.getByProject(project));
  var second=structuralQuotes.change(project,new QuotationStructuralEstimateService.Change(estimate.id(),estimate.id(),true,next.basis(),List.of(),List.of(1)),quotes::getByProject);
  assertEquals(0,d("1401").compareTo(second.getStructuralEstimate().planningTotal()));
  var v2=save("Cubierto en estudio");
  assertEquals(v1.snapshot().quotation().getTotalCost(),v2.snapshot().quotation().getTotalCost());
  assertEquals(List.of(0),history.get(project,1).snapshot().quotation().getStructuralEstimate().excludedBeamAllocations());
  assertEquals(List.of(1),history.get(project,2).snapshot().quotation().getStructuralEstimate().excludedBeamAllocations());
  var diff=history.compare(project,1,2);
  assertFalse(diff.stream().anyMatch(c->c.field().equals("Total")||c.field().equals("Total preliminar de planeación")));
  assertTrue(diff.stream().anyMatch(c->c.field().contains("Trabe / Sala")&&c.before().contains("Ya contemplada")&&c.after().contains("Adicional")));
  assertTrue(diff.stream().anyMatch(c->c.field().contains("Trabe / Estudio")&&c.before().contains("Adicional")&&c.after().contains("Ya contemplada")));
  assertArrayEquals(original,history.download(project,1));
  assertEquals(v1.pdfSha256(),history.get(project,1).pdfSha256());
 }
 @Test void versionsRemainPreliminaryAndCannotBeReadThroughAnotherProject(){
  var q=quotes.getByProject(project);quotes.updateQuotation(q.getId(),QuotationRequestDto.builder().laborCost(BigDecimal.ZERO).indirectCost(BigDecimal.ZERO).profitMargin(BigDecimal.ZERO).coverageScope(new QuotationCoverage.Scope("Pendiente",List.of())).build());
  var v=save("Preliminar intencional");assertFalse(v.snapshot().quotation().getCoverage().complete());
  Long other=projects.createProject(ProjectRequestDto.builder().projectName("Otro "+UUID.randomUUID()).clientName("Prueba").status(ProjectStatus.PENDING).build()).getId();
  assertThrows(QuotationValidationException.class,()->history.get(other,1));
 }
}
