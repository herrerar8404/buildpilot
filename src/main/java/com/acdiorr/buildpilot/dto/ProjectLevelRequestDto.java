package com.acdiorr.buildpilot.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record ProjectLevelRequestDto(
        @NotBlank @Size(max = 100) String name,
        @Digits(integer = 8, fraction = 2) BigDecimal elevation,
        @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal height) {}
