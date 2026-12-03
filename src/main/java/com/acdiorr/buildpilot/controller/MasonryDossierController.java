package com.acdiorr.buildpilot.controller;
import com.acdiorr.buildpilot.dto.MasonryDossierRequest;
import com.acdiorr.buildpilot.service.MasonryDossierService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController @RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/structural-revisions/{revisionId}/masonry")
public class MasonryDossierController {
 private final MasonryDossierService masonry;
 @GetMapping public List<MasonryDossierService.Response> list(@PathVariable Long projectId,@PathVariable Long revisionId){return masonry.list(projectId,revisionId);}
 @GetMapping("/walls") public List<MasonryDossierService.Wall> walls(@PathVariable Long projectId,@PathVariable Long revisionId){return masonry.walls(projectId,revisionId);}
 @PostMapping public ResponseEntity<MasonryDossierService.Response> create(@PathVariable Long projectId,@PathVariable Long revisionId,@Valid @RequestBody MasonryDossierRequest request){return ResponseEntity.status(HttpStatus.CREATED).body(masonry.create(projectId,revisionId,request));}
}
