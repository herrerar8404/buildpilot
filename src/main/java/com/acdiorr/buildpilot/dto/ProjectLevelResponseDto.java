package com.acdiorr.buildpilot.dto;

import com.acdiorr.buildpilot.entity.ProjectLevel;
import java.math.BigDecimal;

public record ProjectLevelResponseDto(Long id, Long projectId, int levelIndex, String name,
        BigDecimal elevation, BigDecimal height, boolean referenceElevation, long roomCount) {
    public static ProjectLevelResponseDto from(ProjectLevel level, long roomCount) {
        return new ProjectLevelResponseDto(level.getId(), level.getProject().getId(), level.getLevelIndex(),
                level.getName(), level.getElevation(), level.getHeight(), level.isReferenceElevation(), roomCount);
    }
}
