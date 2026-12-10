package com.acdiorr.buildpilot.sidewalk;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/sidewalks")
@RequiredArgsConstructor
public class SidewalkController {
    private final SidewalkService sidewalks;

    @GetMapping
    public List<SidewalkService.Result> list(@PathVariable long projectId) { return sidewalks.list(projectId); }

    @PostMapping("/preview")
    public SidewalkService.Preview preview(@PathVariable long projectId, @RequestParam(required=false) Long id,
                                           @RequestBody @Valid SidewalkService.Input input) {
        if (id != null && sidewalks.list(projectId).stream().noneMatch(s -> s.id()==id))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,"Banqueta no disponible.");
        return sidewalks.preview(projectId,id,input);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SidewalkService.Result create(@PathVariable long projectId, @RequestBody @Valid SidewalkService.Input input) {
        return sidewalks.save(projectId,null,input);
    }

    @PutMapping("/{id}")
    public SidewalkService.Result update(@PathVariable long projectId, @PathVariable long id, @RequestBody @Valid SidewalkService.Input input) {
        return sidewalks.save(projectId,id,input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long projectId, @PathVariable long id, @RequestParam long expectedRevision) {
        sidewalks.delete(projectId,id,expectedRevision);
    }
}
