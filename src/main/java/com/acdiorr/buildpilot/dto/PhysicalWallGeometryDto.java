package com.acdiorr.buildpilot.dto;

import com.acdiorr.buildpilot.entity.*;
import java.math.BigDecimal;
import java.util.List;

public record PhysicalWallGeometryDto(Long id, String name, Integer sideNumber, BigDecimal offset,
        BigDecimal length, BigDecimal height, BigDecimal thickness, PhysicalWall.StructuralRole structuralRole,
        List<Opening> openings, Long ownerRoomId, String ownerRoomName, Long sharedRoomId, String sharedRoomName,BigDecimal startX,BigDecimal startY,BigDecimal endX,BigDecimal endY) {
    public record Opening(Long id, RoomOpening.OpeningType type, BigDecimal x, BigDecimal y, BigDecimal width, BigDecimal height) {}
    public static PhysicalWallGeometryDto from(PhysicalWall wall) { return from(wall, wall.getRoom().getId()); }
    public static PhysicalWallGeometryDto from(PhysicalWall wall, Long viewRoomId) {
        boolean opposite = wall.getSharedRoom() != null && wall.getSharedRoom().getId().equals(viewRoomId);
        Room view=opposite?wall.getSharedRoom():wall.getRoom();
        var edge=com.acdiorr.buildpilot.service.PlanGeometry.roomEdge(view,opposite?wall.getSharedSideNumber():wall.getSideNumber());
        BigDecimal offset=opposite?wall.getSharedOffset():wall.getOffset();
        var start=edge.at(offset);var end=edge.at(offset.add(wall.getLength()));
        boolean reverse=opposite && com.acdiorr.buildpilot.service.PlanGeometry.reversed(wall);
        return new PhysicalWallGeometryDto(wall.getId(), wall.getName(), opposite ? wall.getSharedSideNumber() : wall.getSideNumber(), offset.setScale(4),
                wall.getLength().setScale(4), wall.getHeight(), wall.getThickness(), wall.getStructuralRole(),
                wall.getOpenings().stream().map(o -> new Opening(o.getId(), o.getType(), (reverse?wall.getLength().subtract(o.getX()).subtract(o.getWidth()):o.getX()).setScale(4), o.getY(), o.getWidth(), o.getHeight())).toList(),
                wall.getRoom().getId(), wall.getRoom().getName(),
                wall.getSharedRoom() == null ? null : wall.getSharedRoom().getId(),
                wall.getSharedRoom() == null ? null : wall.getSharedRoom().getName(),
                com.acdiorr.buildpilot.service.PlanGeometry.distance(start.x),com.acdiorr.buildpilot.service.PlanGeometry.distance(start.y),
                com.acdiorr.buildpilot.service.PlanGeometry.distance(end.x),com.acdiorr.buildpilot.service.PlanGeometry.distance(end.y));
    }
}
