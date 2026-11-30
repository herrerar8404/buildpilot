package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.service.RoomEstimationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class RoomEstimationController {
    private final RoomEstimationService estimation;

    @PutMapping("/api/v1/rooms/{roomId}/estimation")
    public List<ConstructionElementResponseDto> estimate(@PathVariable Long roomId,
            @Valid @RequestBody RoomEstimationRequestDto request) {
        return estimation.estimate(roomId, request);
    }
}
