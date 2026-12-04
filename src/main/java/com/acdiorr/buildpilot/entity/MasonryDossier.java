package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;
@Entity @Table(name="masonry_dossiers") @Immutable @Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class MasonryDossier {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="structural_revision_id") private StructuralRevision structuralRevision;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="load_package_id") private StructuralLoadPackage loadPackage;
 @Column(nullable=false) private Long revisionNumber;
 @Column(nullable=false,length=120) private String ownerIdentity;
 @Column(nullable=false,columnDefinition="TEXT") private String inputJson;
 @Column(nullable=false,columnDefinition="TEXT") private String reportJson;
 @Column(nullable=false,length=64) private String snapshotHash;
 @Column(nullable=false) private Instant createdAt;
}
