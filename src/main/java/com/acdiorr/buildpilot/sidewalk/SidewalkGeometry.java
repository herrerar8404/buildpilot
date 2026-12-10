package com.acdiorr.buildpilot.sidewalk;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.locationtech.jts.algorithm.Distance;
import org.locationtech.jts.geom.*;
import org.locationtech.jts.operation.buffer.BufferOp;
import org.locationtech.jts.operation.buffer.BufferParameters;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class SidewalkGeometry {
    private SidewalkGeometry() {}
    private static final GeometryFactory FACTORY = new GeometryFactory();
    public record Point(@NotNull @Digits(integer=6,fraction=4) BigDecimal x, @NotNull @Digits(integer=6,fraction=4) BigDecimal y) {
        Coordinate coordinate() { return new Coordinate(x.doubleValue(), y.doubleValue()); }
    }

    public static Polygon polygon(List<Point> vertices) {
        if (vertices.size() < 3 || vertices.stream().map(Point::coordinate).distinct().count() != vertices.size())
            throw invalid("Captura al menos tres vértices distintos, sin repetir el cierre.");
        var coords = new ArrayList<>(vertices.stream().map(Point::coordinate).toList());
        coords.add(coords.get(0));
        var result = FACTORY.createPolygon(coords.toArray(Coordinate[]::new));
        if (!result.isValid() || round(result.getArea()).signum() <= 0)
            throw invalid("El contorno de la banqueta se cruza o carece de área medible.");
        return result;
    }

    public static Polygon route(List<Point> points, BigDecimal width) {
        if (points.size() < 2 || width == null || width.signum() <= 0)
            throw invalid("Captura al menos dos puntos de recorrido y un ancho positivo.");
        var coords = points.stream().map(Point::coordinate).toArray(Coordinate[]::new);
        var line = FACTORY.createLineString(coords);
        if (!line.isSimple() || line.isClosed() || Arrays.stream(coords).distinct().count() != coords.length)
            throw invalid("El eje de la banqueta se cruza o repite puntos. Usa un contorno explícito si necesitas cerrar la figura.");
        double span = width.doubleValue();
        for (int i = 0; i < coords.length - 1; i++) {
            for (int j = 0; j < i - 1; j++) {
                if (Distance.segmentToSegment(coords[i], coords[i + 1], coords[j], coords[j + 1]) < span)
                    throw invalid("Los tramos separados producen franjas solapadas. Ajusta el ancho, la trayectoria o captura el contorno explícito.");
            }
        }
        var params = new BufferParameters(1, BufferParameters.CAP_FLAT, BufferParameters.JOIN_MITRE, 3);
        var shape = BufferOp.bufferOp(line, span / 2, params);
        if (!(shape instanceof Polygon polygon) || polygon.getNumInteriorRing() > 0)
            throw invalid("El recorrido y ancho deben formar una sola superficie exterior sin huecos.");
        return polygon(outline(polygon));
    }

    public static List<Point> outline(Polygon shape) {
        var ring = shape.getExteriorRing().getCoordinates();
        return Arrays.stream(ring, 0, ring.length - 1).map(p -> new Point(round(p.x), round(p.y))).toList();
    }

    public static BigDecimal round(double value) { return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP); }
    public static ResponseStatusException invalid(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
