package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.NormativeRequests.*;
import com.acdiorr.buildpilot.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/normative")
public class NormativeCatalogController {
    private final NormativeCatalogService catalog;
    private final NormativeAccess access;
    private final NormativeDownloader downloader;

    @GetMapping("/access")
    public Map<String,Object> access(HttpServletRequest request) {
        return Map.of("localAdministrationConfigured",access.configured(),
            "canManageCatalog",access.canManage(request),"professionalApprovalAvailable",false,
            "allowedDownloadHosts",downloader.allowedHosts(),"maxDocumentBytes",NormativeDownloader.MAX_BYTES);
    }
    @GetMapping("/documents")
    public List<NormativeCatalogService.Document> documents(@RequestParam(required=false) String q,
                                                           @RequestParam(required=false) String key) {
        return catalog.documents(q,key);
    }
    @GetMapping("/documents/{id}")
    public NormativeCatalogService.Document document(@PathVariable Long id) { return catalog.document(id); }
    @PostMapping("/documents")
    public ResponseEntity<NormativeCatalogService.Document> createDocument(
        @Valid @RequestBody DocumentRequest body,HttpServletRequest request) {
        String actor = access.requireAdmin(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createDocument(body,actor));
    }
    @GetMapping("/documents/{id}/file")
    public ResponseEntity<byte[]> file(@PathVariable Long id,HttpServletRequest request) {
        var file = catalog.file(id,access.canManage(request));
        String suffix = file.mediaType().equals("application/pdf") ? ".pdf" : ".txt";
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType()))
            .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename("normativa-"+id+suffix).build().toString())
            .header("X-Content-Type-Options","nosniff").header("X-Document-SHA256",file.sha256())
            .cacheControl(CacheControl.noStore()).body(file.bytes());
    }
    @GetMapping("/profiles")
    public List<NormativeCatalogService.Profile> profiles(@RequestParam(required=false) String key) {
        return catalog.profiles(key);
    }
    @GetMapping("/profiles/{id}")
    public NormativeCatalogService.Profile profile(@PathVariable Long id) { return catalog.profile(id); }
    @PostMapping("/profiles")
    public ResponseEntity<NormativeCatalogService.Profile> createProfile(
        @Valid @RequestBody ProfileRequest body,HttpServletRequest request) {
        String actor = access.requireAdmin(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createProfile(body,actor));
    }
    @PostMapping("/profiles/{id}/state")
    public NormativeCatalogService.Profile transition(@PathVariable Long id,
        @Valid @RequestBody TransitionRequest body,HttpServletRequest request) {
        if (body.targetState()==ProfileState.APPROVED) access.requireReviewer();
        return catalog.transition(id,body,access.requireAdmin(request));
    }
    @GetMapping("/audit/{kind}/{id}")
    public List<NormativeCatalogService.Audit> audit(@PathVariable String kind,@PathVariable Long id) {
        return catalog.audit(kind,id);
    }
}
