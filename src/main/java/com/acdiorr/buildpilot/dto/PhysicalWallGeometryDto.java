package com.acdiorr.buildpilot.dto;

import com.acdiorr.buildpilot.entity.*;
import java.math.BigDecimal;
import java.util.List;

public record PhysicalWallGeometryDto(Long id, String name, Integer sideNumber, BigDecimal offset,
        BigDecimal length, BigDecimal height, BigDecimal thickness, PhysicalWall.StructuralRole structuralRole,
        List<Opening> openings) {
    public record Opening(Long id, RoomOpening.OpeningType type, BigDecimal x, BigDecimal y, BigDecimal width, BigDecimal height) {}
    public static PhysicalWallGeometryDto from(PhysicalWall wall) {
        return new PhysicalWallGeometryDto(wall.getId(), wall.getName(), wall.getSideNumber(), wall.getOffset(),
                wall.getLength(), wall.getHeight(), wall.getThickness(), wall.getStructuralRole(),
                wall.getOpenings().stream().map(o -> new Opening(o.getId(), o.getType(), o.getX(), o.getY(), o.getWidth(), o.getHeight())).toList());
    }
}
