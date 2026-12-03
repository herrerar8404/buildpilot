package com.acdiorr.buildpilot.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PlanValidationDto(Status status, String units, BigDecimal distanceTolerance,
        Instant checkedAt, List<Issue> issues) {
    public enum Status { VALID, INVALID, INCOMPLETE }
    public enum Severity { ERROR, WARNING, PENDING }
    public record Issue(String code, Severity severity, String message, Long levelId,
            List<Long> roomIds, List<Long> wallIds, List<Long> surfaceIds) {}
}
