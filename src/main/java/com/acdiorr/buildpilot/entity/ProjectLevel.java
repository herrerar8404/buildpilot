package com.acdiorr.buildpilot.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "project_levels")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class ProjectLevel {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;
    @Column(name = "level_index", nullable = false)
    private int levelIndex;
    @Column(nullable = false, length = 100)
    private String name;
    @Column(precision = 10, scale = 2)
    private BigDecimal elevation;
    @Column(precision = 10, scale = 2)
    private BigDecimal height;
    @Column(name = "reference_elevation", nullable = false)
    private boolean referenceElevation;
}
