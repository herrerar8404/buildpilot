package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
@Embeddable @Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SurfaceRect {
    @Column(name="position_x",nullable=false,precision=10,scale=2) private BigDecimal x;
    @Column(name="position_y",nullable=false,precision=10,scale=2) private BigDecimal y;
    @Column(nullable=false,precision=10,scale=2) private BigDecimal width;
    @Column(nullable=false,precision=10,scale=2) private BigDecimal length;
}
