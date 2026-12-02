package com.acdiorr.buildpilot.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity @Table(name = "physical_walls")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class PhysicalWall {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "room_id", nullable = false) private Room room;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "shared_room_id") private Room sharedRoom;
    @Column(name = "shared_side_number") private Integer sharedSideNumber;
    @Column(name = "shared_offset", precision = 10, scale = 2) private BigDecimal sharedOffset;
    @Column(nullable = false, length = 100) private String name;
    @Column(name = "side_number", nullable = false) private Integer sideNumber;
    @Column(name = "side_offset", nullable = false, precision = 10, scale = 2) private BigDecimal offset;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal length;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal height;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal thickness;
    @Enumerated(EnumType.STRING) @Column(name = "structural_role", nullable = false) private StructuralRole structuralRole;
    @OneToMany(mappedBy = "wall", cascade = CascadeType.ALL)
    @OrderBy("id ASC") @Builder.Default private List<WallOpening> openings = new ArrayList<>();
    public enum StructuralRole { UNDETERMINED, PARTITION, LOAD_BEARING_PROPOSED }
    public enum Component { BODY, FACE_A, FACE_B }
}
