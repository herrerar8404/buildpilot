package com.acdiorr.buildpilot.controller;
import com.acdiorr.buildpilot.dto.StructuralLoadRequest;
import com.acdiorr.buildpilot.service.StructuralLoadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController @RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/structural-revisions/{revisionId}/loads")
public class StructuralLoadController {
 private final StructuralLoadService loads;
 @GetMapping public List<StructuralLoadService.Response> list(@PathVariable Long projectId,@PathVariable Long revisionId){return loads.list(projectId,revisionId);}
 @GetMapping("/targets") public List<StructuralLoadService.PhysicalTarget> targets(@PathVariable Long projectId,@PathVariable Long revisionId){return loads.targets(projectId,revisionId);}
 @PostMapping public ResponseEntity<StructuralLoadService.Response> create(@PathVariable Long projectId,@PathVariable Long revisionId,@Valid @RequestBody StructuralLoadRequest request){return ResponseEntity.status(HttpStatus.CREATED).body(loads.create(projectId,revisionId,request));}
}
