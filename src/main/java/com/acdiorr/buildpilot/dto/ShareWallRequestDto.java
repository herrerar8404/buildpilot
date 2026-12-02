package com.acdiorr.buildpilot.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record ShareWallRequestDto(
        @NotNull @Positive Long targetRoomId,
        @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal from,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal length,
        @NotNull @Min(1) @Max(4) Integer targetSideNumber,
        @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal targetOffset) {}
