package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimatePdf;
import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService;
import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService.Estimate;
import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService.Request;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/structural-revisions/{revisionId}/preliminary-layout/selections/{selectionId}/estimates")
public class PreliminaryStructuralEstimateController {
    private final PreliminaryStructuralEstimateService service;

    @GetMapping
    public List<Estimate> list(@PathVariable Long projectId, @PathVariable Long revisionId, @PathVariable Long selectionId) {
        return service.list(projectId, revisionId, selectionId);
    }

    @PostMapping
    public Estimate create(@PathVariable Long projectId, @PathVariable Long revisionId, @PathVariable Long selectionId,
            @Valid @RequestBody Request request) {
        return service.create(projectId, revisionId, selectionId, request);
    }

    @GetMapping("/{estimateId}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable Long projectId, @PathVariable Long revisionId,
            @PathVariable Long selectionId, @PathVariable Long estimateId) {
        var estimate = service.get(projectId, revisionId, selectionId, estimateId);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=presupuesto-preliminar-" + estimateId + ".pdf")
                .body(PreliminaryStructuralEstimatePdf.generate(estimate));
    }
}
