package com.acdiorr.buildpilot.dto;
import com.acdiorr.buildpilot.entity.PlanVertex;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
public record BuildableBoundaryRequest(@NotNull @Size(max=100) List<@NotNull @Valid PlanVertex> contour) {}
