package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
@Entity @Table(name="structural_revisions") @org.hibernate.annotations.Immutable
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class StructuralRevision {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="project_id",nullable=false) private Project project;
 @Column(name="revision_number",nullable=false) private Long revisionNumber;
 @Column(name="architecture_epoch",nullable=false) private Long architectureEpoch;
 @Column(name="schema_version",nullable=false) private Integer schemaVersion;
 @Column(name="owner_identity",nullable=false,length=120) private String ownerIdentity;
 @Column(name="input_json",nullable=false,columnDefinition="TEXT") private String inputJson;
 @Column(name="architecture_json",nullable=false,columnDefinition="TEXT") private String architectureJson;
 @Column(name="context_json",nullable=false,columnDefinition="TEXT") private String contextJson;
 @Column(name="input_hash",nullable=false,length=64) private String inputHash;
 @Column(name="architecture_hash",nullable=false,length=64) private String architectureHash;
 @Column(name="snapshot_hash",nullable=false,length=64) private String snapshotHash;
 @Column(name="created_at",nullable=false) private Instant createdAt;
}
