package com.acdiorr.buildpilot.service;

import static com.acdiorr.buildpilot.recipe.RecipeModels.*;
import static org.junit.jupiter.api.Assertions.*;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.QuotationValidationException;
import com.acdiorr.buildpilot.recipe.RecipeService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;

@SpringBootTest @Transactional
class RecipeIntegrationTest {
    @Autowired RecipeService recipes;
    @Autowired ProjectService projects;
    @Autowired RoomService rooms;
    @Autowired ConstructionElementService elements;
    @Autowired QuotationService quotes;
    @Autowired MaterialService materials;
    @Autowired ElementMaterialService assignments;
    @Autowired jakarta.persistence.EntityManager em;
    Long project,room,element,material;
    static BigDecimal d(String s){return new BigDecimal(s);}
    @BeforeEach void setup(){
        project=projects.createProject(ProjectRequestDto.builder().projectName("Recetas "+UUID.randomUUID()).clientName("Prueba").status(ProjectStatus.PENDING).build()).getId();
        room=rooms.createRoom(project,RoomRequestDto.builder().name("Sala").width(d("4")).length(d("5")).height(d("3")).build()).getId();
        element=elements.createConstructionElement(room,ConstructionElementRequestDto.builder().name("Muro").elementType(ElementType.OTHER).quantity(d("12")).calculatedArea(d("12")).unitMeasure(UnitMeasure.M2).build()).getId();
        material=materials.createMaterial(MaterialRequestDto.builder().name("Block "+UUID.randomUUID()).materialType(MaterialType.OTHER).unitMeasure(UnitMeasure.UNIT).unitPrice(d("10")).isActive(true).build()).getId();
        em.flush(); em.clear();
        quotes.createQuotation(project,QuotationRequestDto.builder().laborCost(d("500")).indirectCost(d("20")).profitMargin(BigDecimal.ZERO)
            .coverageScope(new QuotationCoverage.Scope("Solo muro",List.of(new QuotationCoverage.Entry(element,QuotationCoverage.Disposition.INCLUDED,null,d("12"),null,null,null)))).build());
    }
    Catalog labor(String unit){return recipes.saveResource(null,new CatalogInput(Kind.LABOR,"Cuadrilla",unit,d("80"),true,0L));}
    Resource r(String key,Kind kind,Long id,Mode mode,String consumption,String waste,TimeUnit time,String hours){
        return new Resource(key,kind,id,mode,d(consumption),d(waste),null,time,hours==null?null:d(hours),List.of(),null,null,null);
    }
    Recipe recipe(Resource... resources){return recipes.save(null,new SaveRecipe(0L,new Definition("Muro","Especificación de prueba, no universal","M2",List.of(new Work("muro","Colocación","M2",Source.AREA,Component.COMMON,List.of(resources))))));}
    Application apply(Version version,long revision,Definition adjustment){
        var req=new Apply(version.id(),revision,List.of(),adjustment,null);
        var p=recipes.preview(element,req);
        return recipes.apply(element,new Apply(req.versionId(),revision,req.bindings(),adjustment,p.token()));
    }
    @Test void freezesVersionPricesAndIntegratesScopeWithoutGlobalLaborDoubleCharge(){
        var labor=labor("M2");
        var recipe=recipe(r("block",Kind.MATERIAL,material,Mode.CONSUMPTION,"2","5",null,null),r("labor",Kind.LABOR,labor.id(),Mode.PIECEWORK,"1","0",null,null));
        var app=apply(recipe.versions().get(0),0,null);
        assertEquals(d("25.2000"),app.snapshot().report().lines().get(0).quantity());
        assertEquals(d("252.00"),app.snapshot().report().materials());
        assertEquals(d("960.00"),app.snapshot().report().labor());
        var q=quotes.getByProject(project);
        assertEquals(d("960.00"),q.getLaborCost()); assertEquals(d("500.00"),q.getLegacyLaborCost());
        assertEquals(d("1232.00"),q.getTotalCost()); assertTrue(q.getCoverage().complete());
        recipes.saveResource(labor.id(),new CatalogInput(Kind.LABOR,"Cuadrilla","M2",d("200"),true,labor.revision()));
        var version=recipe.versions().get(0);
        recipes.save(recipe.id(),new SaveRecipe(recipe.revision(),version.definition()));
        assertEquals(d("960.00"),recipes.application(element).snapshot().report().labor());
        assertEquals(version.id(),recipes.application(element).snapshot().versionId());
        assertThrows(QuotationValidationException.class,()->assignments.createElementMaterial(element,material,ElementMaterialRequestDto.builder().requiredQuantity(d("1")).build()));
    }
    @Test void convertsTimeExplicitlyAndOnlyMaterialsHaveWaste(){
        var labor=labor("HOUR");
        var recipe=recipe(r("labor",Kind.LABOR,labor.id(),Mode.TIME,"6","0",TimeUnit.DAY,"8"));
        var app=apply(recipe.versions().get(0),0,null);
        assertEquals(d("16.0000"),app.snapshot().report().lines().get(0).quantity());
        assertEquals(d("1280.00"),app.snapshot().report().labor());
        assertThrows(QuotationValidationException.class,()->recipe(r("bad",Kind.LABOR,labor.id(),Mode.TIME,"6","0",TimeUnit.DAY,null)));
        assertThrows(QuotationValidationException.class,()->recipe(r("bad",Kind.LABOR,labor.id(),Mode.TIME,"6","2",TimeUnit.DAY,"8")));
    }
    @Test void detectsGeometryChangesRejectsStalePreviewAndKeepsManualAdjustments(){
        var recipe=recipe(r("block",Kind.MATERIAL,material,Mode.CONSUMPTION,"2","0",null,null));
        var version=recipe.versions().get(0); apply(version,0,null);
        var p=recipes.preview(element,new Apply(version.id(),1L,List.of(),null,null));
        elements.updateConstructionElement(element,ConstructionElementRequestDto.builder().name("Muro").elementType(ElementType.OTHER).quantity(d("15")).calculatedArea(d("15")).unitMeasure(UnitMeasure.M2).build());
        assertFalse(recipes.application(element).pending().isEmpty());
        assertFalse(quotes.getByProject(project).getCoverage().complete());
        assertThrows(QuotationValidationException.class,()->recipes.apply(element,new Apply(version.id(),1L,List.of(),null,p.token())));
        var old=version.definition(); var work=old.works().get(0);
        var adjusted=new Definition(old.name(),old.description(),old.unit(),List.of(new Work(work.key(),work.name(),"M2",Source.MANUAL,Component.COMMON,work.resources())));
        var b=List.of(new Binding("muro",element,d("13"),"Medición acordada"));
        var preview=recipes.preview(element,new Apply(version.id(),1L,b,adjusted,null));
        var app=recipes.apply(element,new Apply(version.id(),1L,b,adjusted,preview.token()));
        assertTrue(app.snapshot().adjusted()); assertEquals(d("260.00"),app.snapshot().report().total());
        assertEquals(Source.AREA,recipes.recipe(recipe.id()).versions().get(0).definition().works().get(0).source());
        assertThrows(QuotationValidationException.class,()->recipes.apply(element,new Apply(version.id(),1L,b,adjusted,preview.token())));
    }
    @Test void deactivationPreservesExistingApplicationsAndDuplicationIsIndependent(){
        var recipe=recipe(r("block",Kind.MATERIAL,material,Mode.CONSUMPTION,"2","0",null,null));
        apply(recipe.versions().get(0),0,null);
        var copy=recipes.duplicate(recipe.id()); assertNotEquals(recipe.id(),copy.id());
        recipes.activate(recipe.id(),recipe.revision(),false);
        assertNotNull(recipes.application(element));
        assertNotNull(recipes.preview(element,new Apply(recipe.versions().get(0).id(),1L,List.of(),null,null)));
        Long other=elements.createConstructionElement(room,ConstructionElementRequestDto.builder().name("Otro").elementType(ElementType.OTHER).quantity(d("2")).unitMeasure(UnitMeasure.M2).build()).getId();
        assertThrows(QuotationValidationException.class,()->recipes.preview(other,new Apply(recipe.versions().get(0).id(),0L,List.of(),null,null)));
    }
    @Test void rejectsDoubleBillingAndUnknownQuantitiesStayPending(){
        var l=labor("M2");
        assertThrows(QuotationValidationException.class,()->recipe(r("l1",Kind.LABOR,l.id(),Mode.PIECEWORK,"1","0",null,null),r("l2",Kind.LABOR,l.id(),Mode.TIME,"3","0",TimeUnit.HOUR,null)));
        var recipe=recipes.save(null,new SaveRecipe(0L,new Definition("Estructura","Sin resultado","M2",List.of(new Work("s","Acero","KG",Source.STRUCTURAL,Component.COMMON,List.of(r("b",Kind.MATERIAL,material,Mode.CONSUMPTION,"1","0",null,null)))))));
        var app=apply(recipe.versions().get(0),0,null);assertNull(app.snapshot().report().lines().get(0).quantity());
        assertFalse(quotes.getByProject(project).getCoverage().complete());
    }
}
