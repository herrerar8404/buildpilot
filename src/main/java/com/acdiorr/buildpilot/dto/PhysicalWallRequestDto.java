package com.acdiorr.buildpilot.dto;

import com.acdiorr.buildpilot.entity.PhysicalWall.StructuralRole;
import com.acdiorr.buildpilot.entity.RoomOpening.OpeningType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public record PhysicalWallRequestDto(
        @NotBlank @Size(max = 100) String name,
        @NotNull @Min(1) @Max(4) Integer sideNumber,
        @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal offset,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal length,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal height,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal thickness,
        @NotNull StructuralRole structuralRole,
        @NotNull List<@NotNull @Valid Opening> openings) {
    public record Opening(
            @Positive Long id,
            @NotNull OpeningType type,
            @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal x,
            @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal y,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal width,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal height) {}
}
