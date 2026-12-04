package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;
@Entity @Table(name="structural_load_packages") @Immutable @Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class StructuralLoadPackage {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="structural_revision_id") private StructuralRevision structuralRevision;
 @Column(nullable=false) private Long revisionNumber;
 @Column(nullable=false,length=120) private String ownerIdentity;
 @Column(nullable=false,columnDefinition="TEXT") private String inputJson;
 @Column(nullable=false,columnDefinition="TEXT") private String summaryJson;
 @Column(nullable=false,length=64) private String snapshotHash;
 @Column(nullable=false) private Instant createdAt;
}
