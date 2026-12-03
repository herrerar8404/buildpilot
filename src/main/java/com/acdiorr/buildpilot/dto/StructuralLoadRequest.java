package com.acdiorr.buildpilot.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.Provenance;
public record StructuralLoadRequest(
 @NotNull @Min(0) Long expectedRevision,
 @NotBlank @Size(max=120) String ownerIdentity,
 @NotNull @Size(max=100) List<@NotNull @Valid LoadCase> cases,
 @NotNull @Size(max=500) List<@NotNull @Valid Load> loads,
 @NotNull @Size(max=100) List<@NotNull @Valid Combination> combinations) {
 public enum Kind { DEAD,LIVE,WIND,SEISMIC,OTHER }
 public enum Target { PROJECT,WALL,SURFACE }
 public enum Direction { X,Y,Z }
 public record LoadCase(@NotBlank @Size(max=80) String id,@NotBlank @Size(max=160) String name,@NotNull Kind kind,@NotBlank @Size(max=80) String sourceId) {}
 public record Load(@NotBlank @Size(max=80) String id,@NotBlank @Size(max=80) String caseId,
  @NotNull Target target,@Positive Long targetId,@NotNull Direction direction,
  @NotNull @Digits(integer=12,fraction=8) BigDecimal value,@NotBlank @Size(max=40) String unit,
  @NotBlank @Size(max=80) String sourceId,@NotNull Provenance provenance,@Size(max=1000) String assumptionReason) {}
 public record Term(@NotBlank @Size(max=80) String caseId,@NotNull @DecimalMin("-100") @DecimalMax("100") @Digits(integer=3,fraction=8) BigDecimal factor) {}
 public record Combination(@NotBlank @Size(max=80) String id,@NotBlank @Size(max=160) String name,
  @NotBlank @Size(max=80) String sourceId,@NotEmpty @Size(max=100) List<@NotNull @Valid Term> terms) {}
}
