package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;
import java.math.BigDecimal;
@Embeddable @Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class PlanVertex {
    @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2)
    @Column(name="vertex_x",nullable=false,precision=10,scale=2) private BigDecimal x;
    @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2)
    @Column(name="vertex_y",nullable=false,precision=10,scale=2) private BigDecimal y;
}
