package com.acdiorr.buildpilot.dto;
import com.acdiorr.buildpilot.entity.HorizontalSurface;
import java.math.BigDecimal;
import java.util.List;
public record HorizontalSurfaceResponseDto(Long id,String name,HorizontalSurface.Kind kind,
        BigDecimal x,BigDecimal y,BigDecimal width,BigDecimal length,BigDecimal elevation,BigDecimal thickness,
        Long ownerRoomId,String ownerRoomName,BigDecimal netArea,BigDecimal geometricVolume,
        List<Hole> holes,List<Attachment> attachments,List<ConstructionElementResponseDto> components,List<com.acdiorr.buildpilot.entity.PlanVertex> contour) {
    public record Hole(Long id,String name,BigDecimal x,BigDecimal y,BigDecimal width,BigDecimal length) {}
    public record Attachment(Long id,Long roomId,String roomName,Long levelId,HorizontalSurface.Component face,
        BigDecimal x,BigDecimal y,BigDecimal width,BigDecimal length,BigDecimal netArea,List<com.acdiorr.buildpilot.entity.PlanVertex> contour) {}
}
