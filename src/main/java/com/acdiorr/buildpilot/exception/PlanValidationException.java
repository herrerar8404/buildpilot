package com.acdiorr.buildpilot.exception;
import com.acdiorr.buildpilot.dto.PlanValidationDto;
public class PlanValidationException extends RuntimeException {
    private final PlanValidationDto validation;
    public PlanValidationException(PlanValidationDto validation) {
        super(validation.issues().stream().filter(i -> i.severity()==PlanValidationDto.Severity.ERROR)
                .map(PlanValidationDto.Issue::message).collect(java.util.stream.Collectors.joining("; ")));
        this.validation=validation;
    }
    public PlanValidationDto getValidation(){return validation;}
}
