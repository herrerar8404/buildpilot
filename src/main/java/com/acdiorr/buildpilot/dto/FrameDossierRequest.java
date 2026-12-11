package com.acdiorr.buildpilot.dto;

import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.Provenance;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public record FrameDossierRequest(
        @NotNull @Min(0) Long expectedRevision,
        @Positive Long expectedLoadPackageId,
        @NotBlank @Size(max = 120) String ownerIdentity,
        @NotBlank @Size(max = 80) String sourceId,
        @NotNull Provenance provenance,
        @Size(max = 1000) String assumptionReason,
        @NotNull @Size(max = 500) List<@NotNull @Valid Node> nodes,
        @NotNull @Size(max = 500) List<@NotNull @Valid Member> members) {

    public enum Kind { COLUMN, BEAM }

    public record Node(
            @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{1,80}") String id,
            @NotNull @Positive Long levelId,
            @NotNull @Digits(integer = 8, fraction = 8) BigDecimal x,
            @NotNull @Digits(integer = 8, fraction = 8) BigDecimal y,
            @NotNull @Digits(integer = 8, fraction = 8) BigDecimal z,
            @Size(max = 2000) String detailReference) {}

    public record Member(
            @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{1,80}") String id,
            @NotNull Kind kind,
            @NotBlank @Size(max = 80) String startNodeId,
            @NotBlank @Size(max = 80) String endNodeId,
            @Positive @Digits(integer = 8, fraction = 8) BigDecimal sectionWidth,
            @Positive @Digits(integer = 8, fraction = 8) BigDecimal sectionDepth,
            @Size(max = 2000) String detailReference) {}
}
