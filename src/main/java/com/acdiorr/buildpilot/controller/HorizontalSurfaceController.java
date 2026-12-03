package com.acdiorr.buildpilot.controller;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.service.HorizontalSurfaceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/projects/{projectId}/surfaces")
public class HorizontalSurfaceController {
    private final HorizontalSurfaceService service;
    @GetMapping public List<HorizontalSurfaceResponseDto> list(@PathVariable Long projectId){return service.list(projectId);}
    @GetMapping("/{id}") public HorizontalSurfaceResponseDto get(@PathVariable Long projectId,@PathVariable Long id){return service.get(projectId,id);}
    @PostMapping public ResponseEntity<HorizontalSurfaceResponseDto> create(@PathVariable Long projectId,@Valid @RequestBody HorizontalSurfaceRequestDto request){
        var created=service.create(projectId,request);return ResponseEntity.created(URI.create("/api/v1/projects/"+projectId+"/surfaces/"+created.id())).body(created);
    }
    @PutMapping("/{id}") public HorizontalSurfaceResponseDto update(@PathVariable Long projectId,@PathVariable Long id,@Valid @RequestBody HorizontalSurfaceRequestDto request,
            @RequestParam(defaultValue="false") boolean deleteMaterials){return service.update(projectId,id,request,deleteMaterials);}
    @DeleteMapping("/{id}") public ResponseEntity<Void> delete(@PathVariable Long projectId,@PathVariable Long id,@RequestParam(defaultValue="false") boolean deleteMaterials){
        service.delete(projectId,id,deleteMaterials);return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/{id}/attachments/{attachmentId}") public ResponseEntity<Void> unlink(@PathVariable Long projectId,@PathVariable Long id,@PathVariable Long attachmentId,
            @RequestParam(defaultValue="false") boolean deleteMaterials){service.unlink(projectId,id,attachmentId,deleteMaterials);return ResponseEntity.noContent().build();}
    @PostMapping("/{id}/reestimate") public HorizontalSurfaceResponseDto reestimate(@PathVariable Long projectId,@PathVariable Long id){return service.reestimate(projectId,id);}
}
