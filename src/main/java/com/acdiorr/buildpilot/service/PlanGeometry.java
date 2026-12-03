package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.InvalidTemplateApplicationException;
import org.locationtech.jts.geom.*;
import org.locationtech.jts.operation.valid.IsValidOp;
import java.math.*;
import java.util.*;

/** Polygon coordinates are decimal centimetres; distances/projections tolerate 0.0001 m. */
public final class PlanGeometry {
    private PlanGeometry() {}
    public static final double EPS=0.0001;
    // Numerical slack only for distance comparisons, never buffering polygon areas/bounds.
    public static boolean withinTolerance(double distance){return distance<=EPS+1e-9;}
    private static final GeometryFactory FACTORY=new GeometryFactory();
    public record Edge(int number,BigDecimal x1,BigDecimal y1,BigDecimal x2,BigDecimal y2,BigDecimal length,int interiorSign) {
        public double ux(){return x2.subtract(x1).doubleValue()/Math.hypot(x2.subtract(x1).doubleValue(),y2.subtract(y1).doubleValue());}
        public double uy(){return y2.subtract(y1).doubleValue()/Math.hypot(x2.subtract(x1).doubleValue(),y2.subtract(y1).doubleValue());}
        public Coordinate at(BigDecimal offset){return new Coordinate(x1.doubleValue()+ux()*offset.doubleValue(),y1.doubleValue()+uy()*offset.doubleValue());}
        public double project(Coordinate point){return (point.x-x1.doubleValue())*ux()+(point.y-y1.doubleValue())*uy();}
        public double distance(Coordinate point){return Math.abs((point.x-x1.doubleValue())*uy()-(point.y-y1.doubleValue())*ux());}
    }
    public static List<PlanVertex> canonical(List<PlanVertex> input) {
        if(input==null || input.size()<3 || input.size()>100) throw invalid("El contorno necesita entre 3 y 100 vértices ordenados, sin repetir el primero al final.");
        List<PlanVertex> points=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(int i=0;i<input.size();i++) {
            PlanVertex p=input.get(i);
            if(p==null || p.getX()==null || p.getY()==null || p.getX().signum()<0 || p.getY().signum()<0
                    || p.getX().stripTrailingZeros().scale()>2 || p.getY().stripTrailingZeros().scale()>2
                    || p.getX().precision()-p.getX().scale()>8 || p.getY().precision()-p.getY().scale()>8)
                throw invalid("Vértice "+(i+1)+": coordenadas no negativas, hasta dos decimales y ocho dígitos enteros.");
            PlanVertex copy=new PlanVertex(p.getX().setScale(2),p.getY().setScale(2));
            if(!seen.add(copy.getX()+":"+copy.getY())) throw invalid("Vértice repetido en la posición "+(i+1)+"; conserva un polígono simple sin lados de longitud cero.");
            points.add(copy);
        }
        Polygon polygon=polygonUnchecked(points);var error=new IsValidOp(polygon).getValidationError();
        if(error!=null) throw invalid("Contorno inválido: "+error.getMessage()+" cerca de "+error.getCoordinate()+". Revisa los lados que se cruzan.");
        BigDecimal signed=signedArea(points);
        if(signed.signum()==0) throw invalid("Contorno degenerado: el área debe ser positiva.");
        if(signed.abs().precision()-signed.abs().scale()>10) throw invalid("El área del contorno excede la precisión admitida.");
        if(signed.signum()<0) Collections.reverse(points);
        int first=0;
        for(int i=1;i<points.size();i++) if(compare(points.get(i),points.get(first))<0) first=i;
        Collections.rotate(points,-first);
        return points;
    }
    private static int compare(PlanVertex a,PlanVertex b){int c=a.getX().compareTo(b.getX());return c==0?a.getY().compareTo(b.getY()):c;}
    public static BigDecimal signedArea(List<PlanVertex> points) {
        BigDecimal sum=BigDecimal.ZERO;
        for(int i=0;i<points.size();i++){var a=points.get(i);var b=points.get((i+1)%points.size());sum=sum.add(a.getX().multiply(b.getY()).subtract(b.getX().multiply(a.getY())));}
        return sum.divide(new BigDecimal("2")).setScale(4,RoundingMode.HALF_UP);
    }
    private static Polygon polygonUnchecked(List<PlanVertex> points) {
        Coordinate[] ring=new Coordinate[points.size()+1];for(int i=0;i<points.size();i++)ring[i]=new Coordinate(points.get(i).getX().doubleValue(),points.get(i).getY().doubleValue());ring[points.size()]=ring[0].copy();
        return FACTORY.createPolygon(ring);
    }
    public static Polygon polygon(List<PlanVertex> points){return polygonUnchecked(canonical(points));}
    public static List<PlanVertex> rectangle(SurfaceRect b){return List.of(new PlanVertex(b.getX(),b.getY()),new PlanVertex(b.getX().add(b.getWidth()),b.getY()),new PlanVertex(b.getX().add(b.getWidth()),b.getY().add(b.getLength())),new PlanVertex(b.getX(),b.getY().add(b.getLength())));}
    public static Polygon shape(SurfaceRect b,List<PlanVertex> contour){return polygonUnchecked(contour==null || contour.isEmpty()?rectangle(b):contour);}
    public static SurfaceRect bounds(List<PlanVertex> points){
        BigDecimal minX=points.stream().map(PlanVertex::getX).min(BigDecimal::compareTo).orElseThrow(),minY=points.stream().map(PlanVertex::getY).min(BigDecimal::compareTo).orElseThrow();
        return new SurfaceRect(minX,minY,points.stream().map(PlanVertex::getX).max(BigDecimal::compareTo).orElseThrow().subtract(minX),points.stream().map(PlanVertex::getY).max(BigDecimal::compareTo).orElseThrow().subtract(minY));
    }
    public static void prepare(Room room,List<PlanVertex> incoming) {
        if(room.getGeometryMode()==GeometryMode.LEGACY){if(incoming!=null && !incoming.isEmpty())throw invalid("El modelo anterior no adopta vértices automáticamente.");return;}
        if(room.getShapeType()==RoomShapeType.OPEN_AREA) throw invalid("Define RECTANGLE o IRREGULAR y declara abierto/cerrado por separado.");
        if(room.getShapeType()==RoomShapeType.IRREGULAR) {
            var normalized=canonical(incoming==null?room.getContour():incoming);var box=bounds(normalized);
            if(box.getX().signum()!=0 || box.getY().signum()!=0)throw invalid("El contorno local debe comenzar en una caja con mínimo X=0 y Y=0. Usa posición X/Y para trasladar el espacio.");
            room.getContour().clear();room.getContour().addAll(normalized);room.setWidth(box.getWidth());room.setLength(box.getLength());
        } else {
            if(incoming!=null && !incoming.isEmpty())throw invalid("Para capturar vértices selecciona IRREGULAR; el rectángulo usa sus medidas.");
            room.getContour().clear();
        }
    }
    public static void validate(Room room) {
        if(room.getWidth()==null || room.getLength()==null || room.getHeight()==null || room.getWidth().signum()<=0 || room.getLength().signum()<=0 || room.getHeight().signum()<=0)
            throw invalid("Completa ancho, largo y altura positivos.");
        if(room.getShapeType()==RoomShapeType.IRREGULAR) canonical(room.getContour());
        else if(room.getShapeType()!=RoomShapeType.RECTANGLE)throw invalid("El contorno físico debe ser rectangular o un polígono explícito.");
    }
    public static List<PlanVertex> local(Room room){return room.getShapeType()==RoomShapeType.IRREGULAR?room.getContour():rectangle(new SurfaceRect(BigDecimal.ZERO,BigDecimal.ZERO,room.getWidth(),room.getLength()));}
    public static List<PlanVertex> global(Room room){
        if(room.getPositionX()==null || room.getPositionY()==null)throw invalid("Completa las coordenadas del espacio.");
        return local(room).stream().map(p -> new PlanVertex(p.getX().add(room.getPositionX()),p.getY().add(room.getPositionY()))).toList();
    }
    public static List<Edge> localEdges(Room room){return edges(local(room),room.getShapeType()==RoomShapeType.RECTANGLE);}
    public static List<Edge> roomEdges(Room room){return edges(global(room),room.getShapeType()==RoomShapeType.RECTANGLE);}
    public static Edge roomEdge(Room room,int number){var edges=roomEdges(room);if(number<1 || number>edges.size())throw invalid("El lado "+number+" no existe en el contorno de "+room.getName()+".");return edges.get(number-1);}
    private static List<Edge> edges(List<PlanVertex> points,boolean rectangle) {
        List<Edge> result=new ArrayList<>();
        for(int i=0;i<points.size();i++) {
            PlanVertex a=points.get(i),b=points.get((i+1)%points.size());int sign=1;
            if(rectangle && i>=2){PlanVertex swap=a;a=b;b=swap;sign=-1;}
            BigDecimal dx=b.getX().subtract(a.getX()),dy=b.getY().subtract(a.getY());
            BigDecimal length=dx.multiply(dx).add(dy.multiply(dy)).sqrt(MathContext.DECIMAL128).setScale(4,RoundingMode.HALF_UP);
            result.add(new Edge(i+1,a.getX(),a.getY(),b.getX(),b.getY(),length,sign));
        }
        return result;
    }
    public static BigDecimal area(Room room){if(room.getWidth()==null || room.getLength()==null || (room.getGeometryMode()==GeometryMode.LEGACY && room.getShapeType()!=RoomShapeType.RECTANGLE))return null;return signedArea(local(room)).abs();}
    public static BigDecimal perimeter(Room room){if(area(room)==null)return null;return localEdges(room).stream().map(Edge::length).reduce(BigDecimal.ZERO,BigDecimal::add).setScale(4,RoundingMode.HALF_UP);}
    public static boolean reversed(PhysicalWall wall){if(wall.getSharedRoom()==null)return false;var a=roomEdge(wall.getRoom(),wall.getSideNumber());var b=roomEdge(wall.getSharedRoom(),wall.getSharedSideNumber());return a.ux()*b.ux()+a.uy()*b.uy()<0;}
    public static BigDecimal distance(double value){return BigDecimal.valueOf(value).setScale(4,RoundingMode.HALF_UP);}
    private static InvalidTemplateApplicationException invalid(String message){return new InvalidTemplateApplicationException(message);}
}
