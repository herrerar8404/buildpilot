package com.acdiorr.buildpilot.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity @Table(name = "wall_openings")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class WallOpening {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "wall_id", nullable = false) private PhysicalWall wall;
    @Enumerated(EnumType.STRING) @Column(name = "opening_type", nullable = false) private RoomOpening.OpeningType type;
    @Column(name = "position_x", nullable = false, precision = 12, scale = 4) private BigDecimal x;
    @Column(name = "position_y", nullable = false, precision = 10, scale = 2) private BigDecimal y;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal width;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal height;
}
