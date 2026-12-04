package com.acdiorr.buildpilot.history;
import static com.acdiorr.buildpilot.history.QuotationHistoryService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.List;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1")
public class QuotationHistoryController {
 private final QuotationHistoryService service;
 @GetMapping("/commercial-owner") public Owner owner(){return service.owner();}
 @PutMapping("/commercial-owner") public Owner owner(@Valid @RequestBody OwnerInput r){return service.saveOwner(r);}
 @GetMapping("/projects/{id}/quotation-versions") public List<Version> list(@PathVariable Long id){return service.list(id);}
 @PostMapping("/projects/{id}/quotation-versions/preview") public Preview preview(@PathVariable Long id){return service.preview(id);}
 @PostMapping("/projects/{id}/quotation-versions") public Version save(@PathVariable Long id,@Valid @RequestBody Save r){return service.save(id,r);}
 @GetMapping("/projects/{id}/quotation-versions/{number}") public Version get(@PathVariable Long id,@PathVariable long number){return service.get(id,number);}
 @GetMapping("/projects/{id}/quotation-versions/{number}/pdf") public ResponseEntity<byte[]> pdf(@PathVariable Long id,@PathVariable long number){return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=cotizacion-"+id+"-v"+number+".pdf").body(service.download(id,number));}
 @GetMapping("/projects/{id}/quotation-versions/compare") public List<Difference> compare(@PathVariable Long id,@RequestParam long from,@RequestParam long to){return service.compare(id,from,to);}
 @PostMapping("/projects/{id}/quotation-versions/{number}/restore-preview") public RestorePreview restorePreview(@PathVariable Long id,@PathVariable long number){return service.restorePreview(id,number);}
 @PostMapping("/projects/{id}/quotation-versions/{number}/restore") public com.acdiorr.buildpilot.dto.QuotationResponseDto restore(@PathVariable Long id,@PathVariable long number,@Valid @RequestBody Restore r){return service.restore(id,number,r);}
 @PostMapping("/projects/{id}/quotation-draft-basis/resolve") public com.acdiorr.buildpilot.dto.QuotationResponseDto resolve(@PathVariable Long id,@Valid @RequestBody Restore r){return service.resolve(id,r);}
}
