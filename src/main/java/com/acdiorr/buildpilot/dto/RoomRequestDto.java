package com.acdiorr.buildpilot.dto;
import com.acdiorr.buildpilot.entity.PlanVertex;

import com.acdiorr.buildpilot.entity.enums.RoomShapeType;
import com.acdiorr.buildpilot.entity.enums.RoomType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO used for CREATE and UPDATE room requests (POST / PUT).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomRequestDto {

    private Long expectedRevision;

    @NotBlank(message = "Room name is required")
    private String name;

    @jakarta.validation.constraints.Positive
    private Long levelId;
    private com.acdiorr.buildpilot.entity.enums.GeometryMode geometryMode;

    private RoomType roomType;
    private com.acdiorr.buildpilot.entity.Room.Enclosure enclosure;
    @jakarta.validation.Valid @jakarta.validation.constraints.Size(max=100)
    private java.util.List<@jakarta.validation.constraints.NotNull @jakarta.validation.Valid PlanVertex> contour;

    @Schema(description = "Room geometric shape type", example = "RECTANGLE")
    private RoomShapeType shapeType;

    @Schema(description = "Number of effective walls for the room", example = "4")
    @Min(value = 0, message = "wallCount must be nonnegative")
    private Integer wallCount;

    @jakarta.validation.constraints.NotNull
    @DecimalMin(value = "0", inclusive = false)
    @jakarta.validation.constraints.Digits(integer = 8, fraction = 2)
    private BigDecimal width;

    @jakarta.validation.constraints.NotNull
    @DecimalMin(value = "0", inclusive = false)
    @jakarta.validation.constraints.Digits(integer = 8, fraction = 2)
    private BigDecimal length;

    @jakarta.validation.constraints.NotNull
    @DecimalMin(value = "0", inclusive = false)
    @jakarta.validation.constraints.Digits(integer = 8, fraction = 2)
    private BigDecimal height;

    @Schema(description = "X coordinate used for 2D floor plan rendering", example = "12.50")
    @DecimalMin(value = "0.0", inclusive = true, message = "positionX must be greater than or equal to 0")
    @jakarta.validation.constraints.Digits(integer=8,fraction=2)
    private BigDecimal positionX;

    @Schema(description = "Y coordinate used for 2D floor plan rendering", example = "8.75")
    @DecimalMin(value = "0.0", inclusive = true, message = "positionY must be greater than or equal to 0")
    @jakarta.validation.constraints.Digits(integer=8,fraction=2)
    private BigDecimal positionY;

    @Min(0)
    private Integer doorCount;

    @Min(0)
    private Integer windowCount;

    private String observations;

    @AssertTrue(message = "wallCount is not valid for the selected shapeType")
    public boolean isWallCountValidForShape() {
        if (geometryMode == null) return true;
        RoomShapeType effectiveShape = shapeType == null ? RoomShapeType.RECTANGLE : shapeType;
        if (geometryMode == com.acdiorr.buildpilot.entity.enums.GeometryMode.PHYSICAL_WALLS)
            return effectiveShape == RoomShapeType.RECTANGLE || effectiveShape == RoomShapeType.IRREGULAR;
        int effectiveWallCount = wallCount == null
                ? (effectiveShape == RoomShapeType.RECTANGLE ? 4 : 3)
                : wallCount;

        if (effectiveShape == RoomShapeType.OPEN_AREA) {
            return effectiveWallCount >= 2;
        }
        return effectiveWallCount >= 3;
    }
}
