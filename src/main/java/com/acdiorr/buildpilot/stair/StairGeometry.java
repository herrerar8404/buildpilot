package com.acdiorr.buildpilot.stair;

import com.acdiorr.buildpilot.sidewalk.SidewalkGeometry.Point;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.locationtech.jts.geom.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class StairGeometry {
    private static final GeometryFactory GEOMETRY = new GeometryFactory();
    public static final double EPS = 0.0001;
    private StairGeometry() {}

    public enum Direction {
        EAST(1,0), SOUTH(0,1), WEST(-1,0), NORTH(0,-1);
        final int x,y;
        Direction(int x,int y) { this.x=x; this.y=y; }
    }

    public record Flight(@NotNull @Digits(integer=6,fraction=4) BigDecimal x,
        @NotNull @Digits(integer=6,fraction=4) BigDecimal y, @NotNull Direction direction,
        @Min(2) @Max(80) int risers, @NotNull @Positive @Digits(integer=3,fraction=4) BigDecimal going,
        @NotNull Boolean arrivalReplacesTread) {}

    public record Landing(@NotNull @Digits(integer=6,fraction=4) BigDecimal x, @NotNull @Digits(integer=6,fraction=4) BigDecimal y,
        @NotNull @Positive @Digits(integer=3,fraction=4) BigDecimal width,
        @NotNull @Positive @Digits(integer=3,fraction=4) BigDecimal depth, @Positive Long sharedSurfaceId) {}

    public record Run(List<Point> contour, List<List<Point>> treads, Point start, Point end,
        BigDecimal base, BigDecimal top, BigDecimal goingLength, BigDecimal inclinedLength,
        int risers, int treadCount) {}
    public record Pad(List<Point> contour, BigDecimal elevation, Long sharedSurfaceId) {}
    public record Model(BigDecimal rise, BigDecimal riserHeight, int risers, int treadCount, List<Run> flights, List<Pad> landings) {}

    public static Model build(BigDecimal from, BigDecimal to, BigDecimal width, BigDecimal expectedRiser,
                              List<Flight> flights, List<Landing> landings) {
        if (to.compareTo(from)<=0) throw invalid("La llegada debe estar por encima del arranque.");
        if (landings.size()!=flights.size()-1) throw invalid("Captura un descanso entre cada par de tramos.");
        int risers = flights.stream().mapToInt(Flight::risers).sum();
        BigDecimal rise = to.subtract(from);
        BigDecimal step = rise.divide(BigDecimal.valueOf(risers),8,RoundingMode.HALF_UP);
        if (expectedRiser!=null && step.subtract(expectedRiser).abs().compareTo(BigDecimal.valueOf(EPS))>0)
            throw invalid("La contrahuella capturada no coincide con el desnivel y el número de contrahuellas.");
        var runs = new ArrayList<Run>();
        var pads = new ArrayList<Pad>();
        var occupied = new ArrayList<Polygon>();
        int accumulated = 0;
        double w = width.doubleValue();
        for (var flight : flights) {
            var start = new Point(flight.x(),flight.y());
            int steps = flight.risers()-(flight.arrivalReplacesTread()?1:0);
            BigDecimal going = flight.going().multiply(BigDecimal.valueOf(steps));
            BigDecimal base = from.add(step.multiply(BigDecimal.valueOf(accumulated)));
            accumulated += flight.risers();
            BigDecimal top = accumulated==risers ? to : from.add(step.multiply(BigDecimal.valueOf(accumulated)));
            var end = move(start,flight.direction(),going.doubleValue(),0);
            var contour = rectangle(start,end,flight.direction(),w);
            var lines = new ArrayList<List<Point>>();
            for (int i=1;i<=steps;i++) {
                var center = move(start,flight.direction(),flight.going().doubleValue()*i,0);
                lines.add(List.of(move(center,flight.direction(),0,-w/2),move(center,flight.direction(),0,w/2)));
            }
            runs.add(new Run(contour,lines,start,end,base,top,going,
                round(Math.hypot(going.doubleValue(),top.subtract(base).doubleValue())),flight.risers(),steps));
            occupy(occupied,contour);
        }
        for(int i=0;i<landings.size();i++) {
            var landing=landings.get(i);
            var contour=rect(landing.x(),landing.y(),landing.width(),landing.depth());
            var polygon=polygon(contour);
            var boundary=polygon.getBoundary().buffer(EPS);
            if (!boundary.covers(edge(runs.get(i).contour(),1,2)) || !boundary.covers(edge(runs.get(i+1).contour(),0,3)))
                throw invalid("El descanso "+(i+1)+" debe tocar todo el ancho de la salida y del tramo siguiente.");
            occupy(occupied,contour);
            pads.add(new Pad(contour,runs.get(i).top(),landing.sharedSurfaceId()));
        }
        return new Model(rise,step,risers,runs.stream().mapToInt(Run::treadCount).sum(),List.copyOf(runs),List.copyOf(pads));
    }

    /** Treat touching boundaries as continuous, but block duplicate areas. */
    private static void occupy(List<Polygon> occupied,List<Point> points) {
        var shape=polygon(points);
        if (occupied.stream().anyMatch(other -> other.relate(shape,"T********")))
            throw invalid("Un tramo o descanso ocupa la misma superficie que otro.");
        occupied.add(shape);
    }

    public static Point along(Run r,double fraction) {
        return point(r.start().x().doubleValue()+(r.end().x().doubleValue()-r.start().x().doubleValue())*fraction,
            r.start().y().doubleValue()+(r.end().y().doubleValue()-r.start().y().doubleValue())*fraction);
    }

    public static Polygon travelSlice(Run r,double start,double end) {
        var first=polygon(r.contour()).getCoordinates();
        Coordinate a=interpolate(first[0],first[1],start), b=interpolate(first[0],first[1],end);
        Coordinate c=interpolate(first[3],first[2],end), d=interpolate(first[3],first[2],start);
        return GEOMETRY.createPolygon(new Coordinate[]{a,b,c,d,a});
    }

    private static Coordinate interpolate(Coordinate a,Coordinate b,double p) {
        return new Coordinate(a.x+(b.x-a.x)*p,a.y+(b.y-a.y)*p);
    }

    private static List<Point> rectangle(Point start,Point end,Direction dir,double width) {
        return List.of(move(start,dir,0,-width/2),move(end,dir,0,-width/2),move(end,dir,0,width/2),move(start,dir,0,width/2));
    }

    public static List<Point> rect(BigDecimal x,BigDecimal y,BigDecimal width,BigDecimal depth) {
        return List.of(new Point(x,y),new Point(x.add(width),y),new Point(x.add(width),y.add(depth)),new Point(x,y.add(depth)));
    }

    public static Polygon polygon(List<Point> points) {
        var ring=new ArrayList<>(points.stream().map(p->new Coordinate(p.x().doubleValue(),p.y().doubleValue())).toList());
        ring.add(ring.get(0));
        var shape=GEOMETRY.createPolygon(ring.toArray(Coordinate[]::new));
        if (!shape.isValid() || shape.getArea()<=0) throw invalid("El tramo o descanso tiene dimensiones insuficientes.");
        return shape;
    }

    private static LineString edge(List<Point> points,int first,int last) {
        return GEOMETRY.createLineString(new Coordinate[]{coordinate(points.get(first)),coordinate(points.get(last))});
    }

    private static Coordinate coordinate(Point point) { return new Coordinate(point.x().doubleValue(),point.y().doubleValue()); }
    private static Point move(Point start,Direction dir,double forward,double side) {
        return point(start.x().doubleValue()+dir.x*forward-dir.y*side,start.y().doubleValue()+dir.y*forward+dir.x*side);
    }
    private static Point point(double x,double y) { return new Point(round(x),round(y)); }
    public static BigDecimal round(double x) { return BigDecimal.valueOf(x).setScale(4,RoundingMode.HALF_UP); }
    public static ResponseStatusException invalid(String text) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,text); }
    public static ResponseStatusException conflict(String text) { return new ResponseStatusException(HttpStatus.CONFLICT,text); }
}
