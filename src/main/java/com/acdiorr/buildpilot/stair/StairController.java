package com.acdiorr.buildpilot.stair;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/stairs")
public class StairController {
    private final StairService stairs;

    @GetMapping public List<StairService.Saved> list(@PathVariable long projectId) { return stairs.list(projectId); }

    @PostMapping("/preview")
    public StairService.Review preview(@PathVariable long projectId,@RequestParam(required=false) Long id,
                                       @Valid @RequestBody StairService.Input input) { return stairs.preview(projectId,id,input); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StairService.Saved create(@PathVariable long projectId,@Valid @RequestBody StairService.Input input) { return stairs.save(projectId,null,input); }

    @PutMapping("/{id}")
    public StairService.Saved update(@PathVariable long projectId,@PathVariable long id,@Valid @RequestBody StairService.Input input) {
        return stairs.save(projectId,id,input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long projectId,@PathVariable long id,@RequestParam long expectedRevision) {
        stairs.delete(projectId,id,expectedRevision);
    }
}
