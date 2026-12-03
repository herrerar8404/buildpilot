package com.acdiorr.buildpilot.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record ShareWallRequestDto(
        @NotNull @Positive Long targetRoomId,
        @NotNull @DecimalMin("0") @Digits(integer=8, fraction=4) BigDecimal from,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer=8, fraction=4) BigDecimal length,
        @NotNull @Min(1) @Max(100) Integer targetSideNumber,
        @NotNull @DecimalMin("0") @Digits(integer=8, fraction=4) BigDecimal targetOffset) {}
