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
@Table(name = "frame_dossiers")
@Immutable
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FrameDossier {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "structural_revision_id")
    private StructuralRevision structuralRevision;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "load_package_id")
    private StructuralLoadPackage loadPackage;
    @Column(nullable = false)
    private Long revisionNumber;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String inputJson;
    @Column(nullable = false)
    private String snapshotHash;
    @Column(nullable = false)
    private Instant createdAt;
}
