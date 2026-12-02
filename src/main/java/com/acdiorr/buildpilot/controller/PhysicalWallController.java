package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.service.PhysicalWallService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;

@RestController @RequiredArgsConstructor
@RequestMapping("/api/v1/rooms/{roomId}/walls")
public class PhysicalWallController {
    private final PhysicalWallService walls;
    @GetMapping public List<PhysicalWallResponseDto> list(@PathVariable Long roomId) { return walls.list(roomId); }
    @GetMapping("/{wallId}") public PhysicalWallResponseDto get(@PathVariable Long roomId, @PathVariable Long wallId) {
        return walls.get(roomId, wallId);
    }
    @PostMapping("/initialize") public ResponseEntity<Void> initialize(@PathVariable Long roomId) {
        walls.initialize(roomId); return ResponseEntity.noContent().build();
    }
    @PostMapping public ResponseEntity<PhysicalWallResponseDto> create(@PathVariable Long roomId,
            @Valid @RequestBody PhysicalWallRequestDto request) {
        var created = walls.create(roomId, request);
        return ResponseEntity.created(URI.create("/api/v1/rooms/" + roomId + "/walls/" + created.wall().id())).body(created);
    }
    @PutMapping("/{wallId}") public PhysicalWallResponseDto update(@PathVariable Long roomId, @PathVariable Long wallId,
            @Valid @RequestBody PhysicalWallRequestDto request) { return walls.update(roomId, wallId, request); }
    @DeleteMapping("/{wallId}") public ResponseEntity<Void> delete(@PathVariable Long roomId, @PathVariable Long wallId,
            @RequestParam(defaultValue = "false") boolean deleteMaterials) {
        walls.delete(roomId, wallId, deleteMaterials); return ResponseEntity.noContent().build();
    }
    @PostMapping("/{wallId}/sharing") public PhysicalWallResponseDto share(@PathVariable Long roomId, @PathVariable Long wallId,
            @Valid @RequestBody ShareWallRequestDto request) { return walls.share(roomId, wallId, request); }
    @DeleteMapping("/{wallId}/sharing") public ResponseEntity<Void> unshare(@PathVariable Long roomId, @PathVariable Long wallId) {
        walls.unshare(roomId, wallId); return ResponseEntity.noContent().build();
    }
    @PostMapping("/reestimate") public List<PhysicalWallResponseDto> reestimate(@PathVariable Long roomId) {
        return walls.reestimate(roomId);
    }
}
