package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.service.PreliminaryLayoutSelectionService;
import com.acdiorr.buildpilot.service.PreliminaryLayoutSelectionService.Request;
import com.acdiorr.buildpilot.service.PreliminaryLayoutSelectionService.Saved;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/structural-revisions/{revisionId}/preliminary-layout/selections")
public class PreliminaryLayoutSelectionController {
    private final PreliminaryLayoutSelectionService service;

    @GetMapping
    public List<Saved> list(@PathVariable Long projectId, @PathVariable Long revisionId) {
        return service.list(projectId, revisionId);
    }

    @GetMapping("/{selectionId}")
    public Saved get(@PathVariable Long projectId, @PathVariable Long revisionId, @PathVariable Long selectionId) {
        return service.get(projectId, revisionId, selectionId);
    }

    @PostMapping
    public Saved save(@PathVariable Long projectId, @PathVariable Long revisionId, @RequestBody @Valid Request request) {
        return service.save(projectId, revisionId, request);
    }
}
