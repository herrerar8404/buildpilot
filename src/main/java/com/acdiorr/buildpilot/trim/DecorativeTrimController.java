package com.acdiorr.buildpilot.trim;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/decorative-trims")
public class DecorativeTrimController {
    private final DecorativeTrimService service;

    @GetMapping
    public DecorativeTrimService.Inventory list(@PathVariable long projectId) { return service.list(projectId); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DecorativeTrimService.Trim create(@PathVariable long projectId, @Valid @RequestBody DecorativeTrimService.Input input) {
        return service.save(projectId, null, input);
    }

    @PutMapping("/{id}")
    public DecorativeTrimService.Trim update(@PathVariable long projectId, @PathVariable long id,
                                             @Valid @RequestBody DecorativeTrimService.Input input) {
        return service.save(projectId, id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long projectId, @PathVariable long id, @RequestParam long expectedRevision) {
        service.delete(projectId, id, expectedRevision);
    }
}
