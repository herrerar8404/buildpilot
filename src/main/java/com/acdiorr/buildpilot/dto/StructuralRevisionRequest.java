package com.acdiorr.buildpilot.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
public record StructuralRevisionRequest(
 @NotNull @Min(0) Long expectedRevision,
 @NotBlank @Size(max=120) String ownerIdentity,
 @NotNull SystemType system,
 @NotNull @Min(1) @Max(2) Integer declaredLevels,
 @NotBlank @Size(max=200) String occupancy,
 @NotBlank @Size(max=500) String location,
 @Size(max=200) String jurisdiction,
 @Size(max=2000) String preferences,
 @NotNull @Size(max=100) List<@NotNull @Valid Source> sources,
 @NotNull @Size(max=300) List<@NotNull @Valid Measurement> measurements) {
 public enum SystemType { CM1, RC1, MX1 }
 public enum Provenance { MEASURED, SPECIFIED, PRELIMINARY_ASSUMPTION }
 public enum Subject { PROJECT, ROOM, WALL, SURFACE }
 public record Source(@NotBlank @Size(max=80) String id,@NotBlank @Size(max=160) String title,
  @NotBlank @Size(max=2000) String reference,@Size(max=120) String revision,
  @Pattern(regexp="[a-fA-F0-9]{64}") String sha256) {}
 public record Measurement(@NotBlank @Size(max=80) String key,@NotNull Subject subject, @Positive Long subjectId,
  @NotNull @Digits(integer=12,fraction=8) BigDecimal value,@NotBlank @Size(max=40) String unit,
  @NotNull Provenance provenance,@NotBlank @Size(max=80) String sourceId,@Size(max=1000) String assumptionReason) {}
}
