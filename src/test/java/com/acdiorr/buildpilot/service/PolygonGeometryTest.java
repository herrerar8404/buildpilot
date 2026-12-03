package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.InvalidTemplateApplicationException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class PolygonGeometryTest {
    static PlanVertex p(String x,String y){return new PlanVertex(new BigDecimal(x),new BigDecimal(y));}
    static List<PlanVertex> l(){return List.of(p("0","0"),p("4","0"),p("4","2"),p("2","2"),p("2","4"),p("0","4"));}
    Room room(List<PlanVertex> points){var room=Room.builder().name("L").geometryMode(GeometryMode.PHYSICAL_WALLS).shapeType(RoomShapeType.IRREGULAR).width(new BigDecimal("4")).length(new BigDecimal("4")).height(new BigDecimal("3")).positionX(BigDecimal.ZERO).positionY(BigDecimal.ZERO).build();PlanGeometry.prepare(room,points);return room;}
    @Test void exactLAreaAndPerimeterAreIndependentOfStartingVertexAndWinding(){
        var original=room(l());assertEquals(new BigDecimal("12.0000"),PlanGeometry.area(original));assertEquals(new BigDecimal("16.0000"),PlanGeometry.perimeter(original));assertEquals(6,PlanGeometry.localEdges(original).size());
        var rotated=new ArrayList<>(l());Collections.rotate(rotated,2);Collections.reverse(rotated);var changed=room(rotated);
        assertEquals(PlanGeometry.area(original),PlanGeometry.area(changed));assertEquals(PlanGeometry.localEdges(original),PlanGeometry.localEdges(changed));
    }
    @Test void rotatedFootprintAndDiagonalEdgesKeepTrueMeasurements(){
        var points=l().stream().map(v -> new PlanVertex(new BigDecimal("4").subtract(v.getY()),v.getX())).toList();assertEquals(new BigDecimal("12.0000"),PlanGeometry.area(room(points)));
        var triangle=room(List.of(p("0","0"),p("3","0"),p("0","4")));assertEquals(new BigDecimal("6.0000"),PlanGeometry.area(triangle));assertEquals(new BigDecimal("12.0000"),PlanGeometry.perimeter(triangle));assertEquals(new BigDecimal("5.0000"),PlanGeometry.localEdges(triangle).get(1).length());
    }
    @Test void crossingRingsReportTheIntersectionInsteadOfTreatingEnvelopeAsArea(){
        var error=assertThrows(InvalidTemplateApplicationException.class,()->PlanGeometry.canonical(List.of(p("0","0"),p("4","4"),p("0","4"),p("4","0"))));assertTrue(error.getMessage().contains("cerca de"));
    }
    @Test void repeatedVerticesAndDegenerateContoursAreRejected(){
        assertThrows(InvalidTemplateApplicationException.class,()->PlanGeometry.canonical(List.of(p("0","0"),p("1","1"),p("2","2"))));
        assertThrows(InvalidTemplateApplicationException.class,()->PlanGeometry.canonical(List.of(p("0","0"),p("4","0"),p("4","4"),p("0","0"))));
        assertThrows(InvalidTemplateApplicationException.class,()->PlanGeometry.canonical(List.of(p("0","0"),p("1","1"))));
    }
    @Test void localOriginAndCoordinatePrecisionMustBeExplicit(){
        assertThrows(InvalidTemplateApplicationException.class,()->room(List.of(p("1","1"),p("4","1"),p("1","4"))));
        assertThrows(InvalidTemplateApplicationException.class,()->room(List.of(p("0","0"),p("4.001","0"),p("0","4"))));
    }
}
