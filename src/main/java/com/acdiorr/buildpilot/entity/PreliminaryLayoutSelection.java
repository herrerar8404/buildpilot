package com.acdiorr.buildpilot.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

@Entity
@Table(name = "preliminary_layout_selections")
@Immutable
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PreliminaryLayoutSelection {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "structural_revision_id")
    private StructuralRevision structuralRevision;
    @Column(nullable = false)
    private String selectionHash;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String snapshotJson;
    @Column(nullable = false)
    private Instant createdAt;
}
