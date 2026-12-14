package com.acdiorr.buildpilot.controller;
import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.service.StructuralRevisionService;
import com.acdiorr.buildpilot.service.StructuralPreparationService;
import com.acdiorr.buildpilot.service.PreliminaryLayoutService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import jakarta.validation.Valid;
import java.util.List;
@RestController @RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/structural-revisions")
public class StructuralRevisionController {
 private final StructuralRevisionService service;
 private final StructuralPreparationService preparation;
 private final PreliminaryLayoutService preliminary;
 @GetMapping public List<StructuralRevisionResponse> list(@PathVariable Long projectId){return service.list(projectId);}
 @GetMapping("/fields") public List<StructuralRevisionService.Field> fields(@PathVariable Long projectId){service.list(projectId);return service.fields();}
 @GetMapping("/{id}") public StructuralRevisionResponse get(@PathVariable Long projectId,@PathVariable Long id){return service.get(projectId,id);}
 @GetMapping("/{id}/analysis-preparation")
 public StructuralPreparationService.Report preparation(@PathVariable Long projectId,@PathVariable Long id){
  return preparation.inspect(projectId,id);
 }
 @GetMapping("/{id}/preliminary-layout")
 public PreliminaryLayoutService.Preview preliminaryLayout(@PathVariable Long projectId, @PathVariable Long id,
   @RequestParam(name="keepClear", required=false) List<Long> keepClear){
  return preliminary.preview(projectId,id,keepClear==null?List.of():keepClear);
 }
 @PostMapping public ResponseEntity<StructuralRevisionResponse> create(@PathVariable Long projectId,@Valid @RequestBody StructuralRevisionRequest request){var r=service.create(projectId,request);return ResponseEntity.created(java.net.URI.create("/api/v1/projects/"+projectId+"/structural-revisions/"+r.id())).body(r);}
}
