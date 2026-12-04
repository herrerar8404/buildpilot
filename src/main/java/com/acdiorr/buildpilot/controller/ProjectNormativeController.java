package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.NormativeRequests.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import com.acdiorr.buildpilot.service.NormativeCatalogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/normative")
public class ProjectNormativeController {
    private final NormativeCatalogService catalog;
    @GetMapping
    public NormativeCatalogService.ContextHistory context(@PathVariable Long projectId) {
        return catalog.context(projectId);
    }
    @PostMapping
    public ResponseEntity<NormativeCatalogService.Context> create(@PathVariable Long projectId,
        @Valid @RequestBody ProjectContext body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createContext(projectId,body));
    }
    @GetMapping("/eligibility")
    public NormativeCatalogService.Eligibility eligibility(@PathVariable Long projectId,
        @RequestParam(defaultValue="CM1") SystemType capability,
        @RequestParam(defaultValue="1") int levels,@RequestParam(required=false) String use) {
        return catalog.eligibility(projectId,capability,levels,use);
    }
}
