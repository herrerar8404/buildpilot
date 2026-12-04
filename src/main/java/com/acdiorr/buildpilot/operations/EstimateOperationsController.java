package com.acdiorr.buildpilot.operations;
import static com.acdiorr.buildpilot.operations.EstimateOperationsService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/projects/{projectId}/operations")
public class EstimateOperationsController {
    private final EstimateOperationsService service;
    @PostMapping("/delete-preview") public Impact preview(@PathVariable Long projectId,@Valid @RequestBody DeleteRequest r){return service.deletePreview(projectId,r);}
    @PostMapping("/delete") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void delete(@PathVariable Long projectId,@Valid @RequestBody DeleteRequest r){service.delete(projectId,r);}
    @PostMapping("/reprice-preview") public RepricePreview preview(@PathVariable Long projectId,@Valid @RequestBody RepriceRequest r){return service.repricePreview(projectId,r);}
    @PostMapping("/reprice") public RepricePreview reprice(@PathVariable Long projectId,@Valid @RequestBody RepriceRequest r){return service.reprice(projectId,r);}
}
