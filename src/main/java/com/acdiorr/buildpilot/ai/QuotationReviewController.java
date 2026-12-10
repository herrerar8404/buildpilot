package com.acdiorr.buildpilot.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/quotation-review")
@RequiredArgsConstructor
class QuotationReviewController {
    public record Input(@NotBlank @Size(max = 1200) String request) {}
    public record Availability(boolean available) {}

    private final QuotationReviewService review;

    @GetMapping
    Availability availability(@PathVariable long projectId) {
        return new Availability(review.available());
    }

    @PostMapping
    QuotationReviewService.Review review(@PathVariable long projectId, @Valid @RequestBody Input input) {
        return review.review(projectId, input.request());
    }
}
