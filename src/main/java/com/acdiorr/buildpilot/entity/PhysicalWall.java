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
    @Column(nullable = false, length = 100) private String name;
    @Column(name = "side_number", nullable = false) private Integer sideNumber;
    @Column(name = "side_offset", nullable = false, precision = 10, scale = 2) private BigDecimal offset;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal length;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal height;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal thickness;
    @Enumerated(EnumType.STRING) @Column(name = "structural_role", nullable = false) private StructuralRole structuralRole;
    @OneToMany(mappedBy = "wall", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC") @Builder.Default private List<WallOpening> openings = new ArrayList<>();
    public enum StructuralRole { UNDETERMINED, PARTITION, LOAD_BEARING_PROPOSED }
    public enum Component { BODY, FACE_A, FACE_B }
}
