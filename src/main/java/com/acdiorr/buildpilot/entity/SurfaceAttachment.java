package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import lombok.*;
@Entity @Table(name="surface_attachments") @Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SurfaceAttachment {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="surface_id",nullable=false) private HorizontalSurface surface;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="room_id",nullable=false) private Room room;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=10) private HorizontalSurface.Component face;
    @Embedded private SurfaceRect bounds;
    @ElementCollection @CollectionTable(name="surface_attachment_vertices",joinColumns=@JoinColumn(name="attachment_id"))
    @OrderColumn(name="vertex_index") @Builder.Default private java.util.List<PlanVertex> contour=new java.util.ArrayList<>();
}
