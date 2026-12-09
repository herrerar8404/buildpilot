package com.acdiorr.buildpilot.recipe;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public final class RecipeModels {
    private RecipeModels() {}
    public enum Kind { MATERIAL, LABOR, EQUIPMENT }
    public enum Source { AREA, LENGTH, VOLUME, PIECES, MANUAL, STRUCTURAL }
    public enum Component { COMMON, FACE_FINISH }
    public enum Mode { CONSUMPTION, PIECEWORK, TIME }
    public enum TimeUnit { HOUR, DAY }
    public record CatalogInput(@NotNull Kind kind, @NotBlank @Size(max=150) String name,
            @NotBlank @Size(max=30) String unit, @NotNull @DecimalMin("0") @Digits(integer=10,fraction=2) BigDecimal price,
            boolean active, @NotNull @PositiveOrZero Long expectedRevision) {}
    public record Catalog(Long id, Kind kind, String name, String unit, BigDecimal price, boolean active, Long revision) {}
    public record Resource(@NotBlank @Size(max=60) String key, @NotNull Kind kind, @NotNull @Positive Long catalogId,
            @NotNull Mode mode, @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=4) BigDecimal consumption,
            @DecimalMin("0") @DecimalMax("100") BigDecimal waste,
            @DecimalMin("0") @Digits(integer=10,fraction=2) BigDecimal price,
            TimeUnit productivityUnit, @DecimalMin(value="0",inclusive=false) @DecimalMax("24") BigDecimal hoursPerDay,
            @NotNull @Size(max=30) List<@NotBlank String> covers,
            String name, String unit, String priceOrigin) {}
    public record Work(@NotBlank @Size(max=60) String key, @NotBlank @Size(max=150) String name,
            @NotBlank @Size(max=30) String unit, @NotNull Source source, @NotNull Component component,
            @NotEmpty @Size(max=50) List<@NotNull @Valid Resource> resources) {}
    public record Definition(@NotBlank @Size(max=150) String name, @Size(max=2000) String description,
            @NotBlank @Size(max=30) String unit, @NotEmpty @Size(max=50) List<@NotNull @Valid Work> works) {}
    public record SaveRecipe(@NotNull @PositiveOrZero Long expectedRevision, @NotNull @Valid Definition definition) {}
    public record Recipe(Long id, boolean active, Long revision, List<Version> versions) {}
    public record Version(Long id, Long number, Definition definition, String createdAt) {}
    public record Binding(@NotBlank String workKey, @Positive Long elementId,
            @DecimalMin(value="0",inclusive=false) @Digits(integer=10,fraction=4) BigDecimal manualQuantity,
            @Size(max=500) String provenance) {}
    public record Apply(@NotNull @Positive Long versionId, @NotNull @PositiveOrZero Long expectedRevision,
            @NotNull @Size(max=50) List<@NotNull @Valid Binding> bindings,
            @Valid Definition adjustment, @Size(max=64) String previewToken) {}
    public record Line(String workKey, String resourceKey, String work, String name, Kind kind,
            BigDecimal basis, String workUnit, BigDecimal quantity, String unit, BigDecimal price,
            BigDecimal waste, BigDecimal cost, String origin) {}
    public record Basis(String workKey, Long elementId, Source source, BigDecimal quantity, String origin) {}
    public record Report(List<Line> lines, List<Basis> bases, List<String> pending,
            BigDecimal materials, BigDecimal labor, BigDecimal equipment, BigDecimal total) {}
    public record Snapshot(Long versionId, Definition definition, List<Binding> bindings, Report report, boolean adjusted) {}
    public record Application(Long elementId, Long recipeId, Long revision, Snapshot snapshot, List<String> pending) {}
    public record Preview(String token, Snapshot proposed, Application previous) {}
}
