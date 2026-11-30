package com.acdiorr.buildpilot.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;
import java.math.BigDecimal;

/** A measured opening in one of the four rectangular walls (1/3 width, 2/4 length). */
@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomOpening {
    @NotNull @Min(1) @Max(4)
    @Column(name = "wall_number", nullable = false)
    private Integer wallNumber;
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "opening_type", nullable = false)
    private OpeningType type;
    @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2)
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal width;
    @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2)
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal height;
    public enum OpeningType { DOOR, WINDOW }
}
