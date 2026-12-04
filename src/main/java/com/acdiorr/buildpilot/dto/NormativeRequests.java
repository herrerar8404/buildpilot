package com.acdiorr.buildpilot.dto;

import jakarta.validation.Valid;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class NormativeRequests {
    private NormativeRequests() {}
    public enum Scope { COUNTRY, REGION, MUNICIPALITY }
    public enum DocumentMode { REFERENCE, UPLOAD, DOWNLOAD }
    public enum ProfileState { DRAFT, IN_REVIEW, APPROVED, RETIRED }

    public record Location(
        @Pattern(regexp="[A-Z]{2}") String countryCode,
        @Size(max=120) String country, @Size(max=160) String region,
        @Size(max=160) String municipality, @Size(max=160) String locality,
        @Size(max=1000) String address,
        @DecimalMin("-90") @DecimalMax("90") @Digits(integer=3,fraction=8) BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") @Digits(integer=3,fraction=8) BigDecimal longitude) {}

    public record Territory(
        @NotNull Scope scope, @NotBlank @Pattern(regexp="[A-Z]{2}") String countryCode,
        @NotBlank @Size(max=120) String country,
        @Size(max=160) String region, @Size(max=160) String municipality) {}

    public record ProjectContext(
        @NotNull @Min(0) Long expectedRevision, @NotNull @Valid Location location,
        @Positive Long profileVersionId, @NotBlank @Size(max=160) String capturedBy,
        @NotBlank @Size(max=2000) String reason) {}

    public record DocumentMetadata(
        @NotBlank @Size(max=200) String title, @NotBlank @Size(max=200) String issuer,
        @NotNull @Valid Territory territory, @Size(max=160) String referenceCode,
        @NotBlank @Size(max=120) String edition, LocalDate publicationDate,
        @Size(max=2000) String amendments, LocalDate effectiveFrom, LocalDate effectiveUntil,
        @Size(max=2000) String declaredValidity, @Size(max=2000) String sourceUrl,
        @NotBlank @Size(max=2000) String sourceDescription,
        @NotNull Boolean storageAllowed, @NotNull Boolean redistributionAllowed,
        @NotBlank @Size(max=2000) String rightsBasis) {}

    public record DocumentRequest(
        @NotBlank @Pattern(regexp="[A-Za-z0-9._-]{1,80}") String key,
        @NotNull @Min(0) Long expectedRevision, @NotNull DocumentMode mode,
        @NotNull @Valid DocumentMetadata metadata,
        @Size(max=11184812) String contentBase64, @Size(max=80) String mediaType,
        @NotBlank @Size(max=2000) String reason) {}

    public record ProfileMetadata(
        @NotBlank @Size(max=200) String title, @NotNull @Valid Territory territory,
        @NotBlank @Size(max=120) String normativeEdition,
        @NotBlank @Size(max=4000) String scopeDescription,
        @NotNull @Min(1) @Max(2) Integer maxLevels,
        @NotEmpty @Size(max=30) List<@NotBlank @Size(max=200) String> uses,
        @NotEmpty @Size(max=3) List<@NotNull SystemType> capabilities,
        @NotNull @Size(max=200) List<@NotNull @Positive Long> documentVersionIds,
        @Size(max=160) String methodRevision, @Size(max=160) String engineVersion,
        @Size(max=160) String implementationRevision,
        @NotNull @Size(max=200) List<@NotBlank @Size(max=1000) String> implementedClauses,
        @NotNull @Size(max=200) List<@NotBlank @Size(max=1000) String> excludedClauses,
        @NotNull @Size(max=200) List<@NotBlank @Size(max=500) String> requiredInputs,
        @NotBlank @Size(max=120) String units,
        @Size(max=4000) String validationReference) {}

    public record ProfileRequest(
        @NotBlank @Pattern(regexp="[A-Za-z0-9._-]{1,80}") String key,
        @NotNull @Min(0) Long expectedRevision, @NotNull @Valid ProfileMetadata metadata,
        @NotBlank @Size(max=2000) String reason) {}

    public record TransitionRequest(
        @NotNull ProfileState expectedState, @NotNull ProfileState targetState,
        @NotBlank @Size(max=2000) String reason) {}
}
