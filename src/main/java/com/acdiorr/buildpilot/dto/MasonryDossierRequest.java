package com.acdiorr.buildpilot.dto;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.Provenance;
public record MasonryDossierRequest(
 @NotNull @Min(0) Long expectedRevision,@Positive Long expectedLoadPackageId,
 @NotBlank @Size(max=120) String ownerIdentity,
 @NotNull @Size(max=500) List<@NotNull @Valid Panel> panels,
 @NotNull @Size(max=1000) List<@NotNull @Valid Confinement> confinement) {
 public enum Kind { CASTILLO,CADENA }
 public record Panel(@NotNull @Positive Long wallId,
  @Size(max=1000) String pieceSpecification,@Size(max=1000) String mortarSpecification,@Size(max=1000) String assemblyReference,
  @Size(max=2000) String slabConnection,@Size(max=2000) String foundationConnection,
  @NotBlank @Size(max=80) String sourceId,@NotNull Provenance provenance,@Size(max=1000) String assumptionReason) {}
 public record Point(
  @NotNull @Digits(integer=8,fraction=8) BigDecimal x,
  @NotNull @Digits(integer=8,fraction=8) BigDecimal y,
  @NotNull @Digits(integer=8,fraction=8) BigDecimal z) {}
 public record Axis(@NotNull @Valid Point start, @NotNull @Valid Point end) {}
 public record Confinement(@NotBlank @Size(max=80) String physicalId,@NotNull Kind kind,
  @NotEmpty @Size(max=100) List<@NotNull @Positive Long> wallIds,
  @Positive @Digits(integer=8,fraction=8) BigDecimal length,
  @Positive @Digits(integer=8,fraction=8) BigDecimal sectionWidth,
  @Positive @Digits(integer=8,fraction=8) BigDecimal sectionDepth,
  @Size(max=2000) String detailReference,@NotBlank @Size(max=80) String sourceId,
  @NotNull Provenance provenance,@Size(max=1000) String assumptionReason,
  @JsonInclude(JsonInclude.Include.NON_NULL) @Valid Axis axis) {}
}
