package com.acdiorr.buildpilot.entity;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.*;
@Entity @Table(name="horizontal_surfaces") @Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class HorizontalSurface {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="project_id",nullable=false) private Project project;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="owner_room_id",nullable=false) private Room ownerRoom;
    @Column(nullable=false,length=100) private String name;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Kind kind;
    @Embedded private SurfaceRect bounds;
    @ElementCollection @CollectionTable(name="surface_vertices",joinColumns=@JoinColumn(name="surface_id"))
    @OrderColumn(name="vertex_index") @Builder.Default private java.util.List<PlanVertex> contour=new java.util.ArrayList<>();
    /** Absolute elevation of TOP; BOTTOM is elevation minus thickness. */
    @Column(nullable=false,precision=10,scale=2) private BigDecimal elevation;
    @Column(nullable=false,precision=10,scale=2) private BigDecimal thickness;
    @OneToMany(mappedBy="surface",cascade=CascadeType.ALL,orphanRemoval=true) @OrderBy("id ASC")
    @Builder.Default private List<SurfaceHole> holes=new ArrayList<>();
    @OneToMany(mappedBy="surface",cascade=CascadeType.ALL,orphanRemoval=true) @OrderBy("id ASC")
    @Builder.Default private List<SurfaceAttachment> attachments=new ArrayList<>();
    public enum Kind { FLOOR, ROOF, INTERFLOOR }
    public enum Component { BODY, TOP, BOTTOM }
}
