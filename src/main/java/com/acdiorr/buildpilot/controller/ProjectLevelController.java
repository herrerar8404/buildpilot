package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.service.ProjectLevelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/levels")
public class ProjectLevelController {
    private final ProjectLevelService levels;

    @GetMapping
    public List<ProjectLevelResponseDto> list(@PathVariable Long projectId) { return levels.list(projectId); }

    @GetMapping("/{levelId}")
    public ProjectLevelResponseDto get(@PathVariable Long projectId, @PathVariable Long levelId) {
        return levels.get(projectId, levelId);
    }

    @PostMapping
    public ResponseEntity<ProjectLevelResponseDto> create(@PathVariable Long projectId,
            @Valid @RequestBody ProjectLevelRequestDto request) {
        var created = levels.create(projectId, request);
        return ResponseEntity.created(URI.create("/api/v1/projects/" + projectId + "/levels/" + created.id())).body(created);
    }

    @PutMapping("/{levelId}")
    public ProjectLevelResponseDto update(@PathVariable Long projectId, @PathVariable Long levelId,
            @Valid @RequestBody ProjectLevelRequestDto request) { return levels.update(projectId, levelId, request); }

    @DeleteMapping("/{levelId}")
    public ResponseEntity<Void> delete(@PathVariable Long projectId, @PathVariable Long levelId,
            @RequestParam(defaultValue = "false") boolean deleteRooms) {
        levels.delete(projectId, levelId, deleteRooms);
        return ResponseEntity.noContent().build();
    }
}
