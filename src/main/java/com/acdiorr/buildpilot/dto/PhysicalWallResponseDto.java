package com.acdiorr.buildpilot.dto;
import java.math.BigDecimal;
import java.util.List;
public record PhysicalWallResponseDto(PhysicalWallGeometryDto wall, BigDecimal netArea,
        BigDecimal geometricVolume, List<ConstructionElementResponseDto> components) {}
