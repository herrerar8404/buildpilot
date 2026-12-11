package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.FrameDossierRequest;
import com.acdiorr.buildpilot.service.FrameDossierService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/structural-revisions/{revisionId}/frames")
public class FrameDossierController {
    private final FrameDossierService service;

    @GetMapping
    public FrameDossierService.Workspace list(@PathVariable Long projectId, @PathVariable Long revisionId) {
        return service.list(projectId, revisionId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FrameDossierService.Version create(@PathVariable Long projectId, @PathVariable Long revisionId,
            @RequestBody @Valid FrameDossierRequest request) {
        return service.create(projectId, revisionId, request);
    }
}
