package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.PhysicalWallRequestDto;
import com.acdiorr.buildpilot.dto.ProjectLevelRequestDto;
import com.acdiorr.buildpilot.dto.ProjectRequestDto;
import com.acdiorr.buildpilot.dto.RoomRequestDto;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import com.acdiorr.buildpilot.entity.PhysicalWall.StructuralRole;
import com.acdiorr.buildpilot.entity.RoomOpening.OpeningType;
import com.acdiorr.buildpilot.entity.enums.ProjectStatus;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class PreliminaryLayoutIntegrationTest {
    @Autowired private PreliminaryLayoutService layouts;
    @Autowired private ProjectService projects;
    @Autowired private ProjectLevelService levels;
    @Autowired private RoomService rooms;
    @Autowired private StructuralRevisionService revisions;
    @Autowired private PhysicalWallService walls;

    private Long project;
    private Long ground;

    @BeforeEach
    void setup() {
        project = projects.createProject(ProjectRequestDto.builder().projectName("BP016").clientName("Test")
                .status(ProjectStatus.PENDING).landWidth(d("20")).landLength(d("20")).build()).getId();
        ground = levels.list(project).get(0).id();
    }

    @AfterEach
    void cleanup() {
        projects.deleteProject(project);
    }

    @Test
    void findsOnlyExactMatchesAcrossBothLevelsAndUsesTheFrozenPlan() {
        Long upper = levels.create(project, new ProjectLevelRequestDto("Alta", d("3"), d("3"))).id();
        Long lowerRoom = rooms.createRoom(project, room(ground)).getId();
        Long upperRoom = rooms.createRoom(project, room(upper)).getId();
        Long groundWall = wall(lowerRoom, 1, List.of());
        wall(lowerRoom, 2, List.of());
        Long upperWall = wall(upperRoom, 1, List.of());
        Long revision = capture(2, SystemType.RC1);

        var first = layouts.preview(project, revision, List.of());
        assertEquals(first, layouts.preview(project, revision, List.of()));
        assertEquals(1, first.alternatives().size());
        var x = first.alternatives().get(0);
        assertEquals(PreliminaryLayoutService.Direction.X, x.direction());
        assertEquals(2, x.columnAxes().size());
        assertEquals(List.of(new PreliminaryLayoutService.WallReference(ground, groundWall),
                new PreliminaryLayoutService.WallReference(upper, upperWall)), x.beamAxes().get(0).sourceWalls());

        wall(upperRoom, 2, List.of());
        var historic = layouts.preview(project, revision, List.of());
        assertTrue(historic.stale());
        assertEquals(first.alternatives(), historic.alternatives());
        assertEquals(first.snapshotHash(), historic.snapshotHash());
    }

    @Test
    void rulesOutOpeningsAndProtectedRoomBoundariesAndRejectsForeignRooms() {
        Long room = rooms.createRoom(project, room(ground)).getId();
        wall(room, 1, List.of(new PhysicalWallRequestDto.Opening(null, OpeningType.DOOR,
                d("1"), d("0"), d("1"), d("2"))));
        wall(room, 2, List.of());
        Long revision = capture(1, SystemType.RC1);

        var available = layouts.preview(project, revision, List.of());
        assertEquals(1, available.alternatives().size());
        assertEquals(PreliminaryLayoutService.Direction.Y, available.alternatives().get(0).direction());
        assertTrue(layouts.preview(project, revision, List.of(room)).alternatives().isEmpty());
        assertThrows(StructuralConflictException.class, () -> layouts.preview(project, revision, List.of(Long.MAX_VALUE)));
        assertTrue(layouts.preview(project, capture(1, SystemType.CM1), List.of()).alternatives().isEmpty());
    }

    private Long capture(int declaredLevels, SystemType type) {
        return revisions.create(project, new StructuralRevisionRequest((long) revisions.list(project).size(),
                "Local", type, declaredLevels, "Casa", "Sitio", null, null, List.of(), List.of())).id();
    }

    private RoomRequestDto room(Long level) {
        return RoomRequestDto.builder().name("Espacio").levelId(level)
                .positionX(d("0")).positionY(d("0")).width(d("4")).length(d("4")).height(d("3")).build();
    }

    private Long wall(Long room, int side, List<PhysicalWallRequestDto.Opening> openings) {
        return walls.create(room, new PhysicalWallRequestDto("Muro", side, d("0"), d("4"), d("3"), d("0.15"),
                StructuralRole.UNDETERMINED, openings)).wall().id();
    }

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }
}
