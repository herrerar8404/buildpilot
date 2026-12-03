package com.acdiorr.buildpilot.dto;
import com.acdiorr.buildpilot.entity.PlanVertex;
import com.acdiorr.buildpilot.entity.HorizontalSurface;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
public record HorizontalSurfaceRequestDto(
        @NotBlank @Size(max=100) String name,
        @NotNull HorizontalSurface.Kind kind,
        @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal x,
        @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal y,
        @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=2) BigDecimal width,
        @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=2) BigDecimal length,
        @NotNull @Digits(integer=8,fraction=2) BigDecimal elevation,
        @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=2) BigDecimal thickness,
        @NotNull List<@NotNull @Valid Hole> holes,
        @NotNull List<@NotNull @Valid Attachment> attachments,
        @Valid @Size(max=100) List<@NotNull @Valid PlanVertex> contour) {
    public HorizontalSurfaceRequestDto(String name,HorizontalSurface.Kind kind,BigDecimal x,BigDecimal y,BigDecimal width,BigDecimal length,
            BigDecimal elevation,BigDecimal thickness,List<Hole> holes,List<Attachment> attachments) {
        this(name,kind,x,y,width,length,elevation,thickness,holes,attachments,null);
    }
    public record Hole(@Positive Long id, @NotBlank @Size(max=100) String name,
        @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal x,
        @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal y,
        @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=2) BigDecimal width,
        @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=2) BigDecimal length) {}
    public record Attachment(@Positive Long id, @NotNull @Positive Long roomId,
        @NotNull HorizontalSurface.Component face,
        @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal x,
        @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal y,
        @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=2) BigDecimal width,
        @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=8,fraction=2) BigDecimal length,
        @Valid @Size(max=100) List<@NotNull @Valid PlanVertex> contour) {
        public Attachment(Long id,Long roomId,HorizontalSurface.Component face,BigDecimal x,BigDecimal y,BigDecimal width,BigDecimal length) {
            this(id,roomId,face,x,y,width,length,null);
        }
    }
}
