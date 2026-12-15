package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.QuotationResponseDto;
import com.acdiorr.buildpilot.service.QuotationService;
import com.acdiorr.buildpilot.service.QuotationStructuralEstimateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/quotation/structural-estimate")
public class QuotationStructuralEstimateController {
    private final QuotationService quotes;
    private final QuotationStructuralEstimateService integration;

    @GetMapping("/{estimateId}/candidate")
    public QuotationStructuralEstimateService.Candidate candidate(@PathVariable Long projectId, @PathVariable Long estimateId) {
        return integration.candidate(projectId, estimateId, quotes.getByProject(projectId));
    }

    @PutMapping
    public QuotationResponseDto change(@PathVariable Long projectId,
            @Valid @RequestBody QuotationStructuralEstimateService.Change change) {
        return integration.change(projectId, change, quotes::getByProject);
    }
}
