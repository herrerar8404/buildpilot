package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import lombok.*;
@Entity @Table(name="surface_holes") @Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SurfaceHole {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="surface_id",nullable=false) private HorizontalSurface surface;
    @Column(nullable=false,length=100) private String name;
    @Embedded private SurfaceRect bounds;
}
