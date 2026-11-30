package com.acdiorr.buildpilot.dto;

import com.acdiorr.buildpilot.entity.RoomOpening;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.List;

@Data
public class RoomEstimationRequestDto {
    /** Full replacement, not an increment. Repeating a request never subtracts twice. */
    @NotNull @Size(max = 100) @Valid
    private List<@NotNull RoomOpening> openings;
}
