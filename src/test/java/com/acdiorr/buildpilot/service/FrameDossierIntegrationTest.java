package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.FrameDossierRequest;
import com.acdiorr.buildpilot.dto.FrameDossierRequest.Kind;
import com.acdiorr.buildpilot.dto.FrameDossierRequest.Member;
import com.acdiorr.buildpilot.dto.FrameDossierRequest.Node;
import com.acdiorr.buildpilot.dto.ProjectLevelRequestDto;
import com.acdiorr.buildpilot.dto.ProjectRequestDto;
import com.acdiorr.buildpilot.dto.StructuralLoadRequest;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.Provenance;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.Source;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import com.acdiorr.buildpilot.entity.enums.ProjectStatus;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class FrameDossierIntegrationTest {
    @Autowired private FrameDossierService frames;
    @Autowired private ProjectService projects;
    @Autowired private ProjectLevelService levels;
    @Autowired private StructuralRevisionService revisions;
    @Autowired private StructuralLoadService loads;
    @Autowired private JdbcTemplate sql;
    private Long project;
    private Long ground;
    private Long upper;
    private Long revision;

    @BeforeEach
    void createProject() {
        project = projects.createProject(ProjectRequestDto.builder().projectName("BP014").clientName("Test")
                .status(ProjectStatus.PENDING).landWidth(BigDecimal.TEN).landLength(BigDecimal.TEN).build()).getId();
        ground = levels.list(project).get(0).id();
        upper = levels.create(project, new ProjectLevelRequestDto("Alta", new BigDecimal("3"), new BigDecimal("3"))).id();
        revision = capture(0, SystemType.RC1);
    }

    @AfterEach
    void deleteProject() {
        projects.deleteProject(project);
    }

    @Test
    void preservesSharedNodeAcrossTwoLevelsAndTracksLoadAndDossierVersions() {
        var first = frames.create(project, revision, request(0, null, nodes(), members()));
        assertEquals(nodes(), first.input().nodes());
        assertEquals(members(), first.input().members());
        assertEquals("NOT_RUN", first.executionState());
        assertEquals("NOT_CHECKED", first.verificationState());
        assertFalse(first.stale());
        assertTrue(first.pending().contains("Falta completar la sección de E1."));

        var load = loads.create(project, revision, new StructuralLoadRequest(0L, "Local", List.of(), List.of(), List.of()));
        var changed = frames.list(project, revision);
        assertEquals(load.id(), changed.currentLoadPackageId());
        assertTrue(changed.history().get(0).stale());
        assertThrows(StructuralConflictException.class, () -> frames.create(project, revision, request(1, null, nodes(), members())));

        var second = frames.create(project, revision, request(1, load.id(), nodes(), members()));
        assertEquals(load.id(), second.loadPackageId());
        assertFalse(second.stale());
        assertThrows(StructuralConflictException.class, () -> frames.create(project, revision, request(1, load.id(), nodes(), members())));
        assertThrows(DataAccessException.class, () -> sql.update("UPDATE frame_dossiers SET revision_number = 20 WHERE id = ?", first.id()));
        assertEquals(first.snapshotHash(), frames.list(project, revision).history().get(1).snapshotHash());
        capture(1, SystemType.MX1);
        assertTrue(frames.list(project, revision).history().get(0).stale());
        assertThrows(StructuralConflictException.class, () -> frames.create(project, revision, request(2, load.id(), nodes(), members())));
    }

    @Test
    void rejectsForeignPlantsInvalidConnectionsAndMasonryOnlySystems() {
        var foreign = List.of(node("N1", Long.MAX_VALUE, 0, 0));
        assertThrows(StructuralConflictException.class, () -> frames.create(project, revision, request(0, null, foreign, List.of())));
        var unknown = List.of(new Member("E1", Kind.COLUMN, "N1", "missing", null, null, null));
        assertThrows(StructuralConflictException.class, () -> frames.create(project, revision, request(0, null, nodes(), unknown)));
        var coincident = List.of(node("N1", ground, 0, 0), node("N2", ground, 0, 0), node("N3", upper, 4, 3));
        assertThrows(StructuralConflictException.class, () -> frames.create(project, revision, request(0, null, coincident, members())));
        assertTrue(frames.list(project, revision).history().isEmpty());
        var cm = capture(1, SystemType.CM1);
        assertThrows(StructuralConflictException.class, () -> frames.create(project, cm, request(0, null, nodes(), members())));
    }

    private Long capture(long expected, SystemType system) {
        return revisions.create(project, new StructuralRevisionRequest(expected, "Local", system, 2, "Casa",
                "Sitio", null, null, List.of(new Source("s", "Plano de prueba", "Local", "1", null)), List.of())).id();
    }

    private FrameDossierRequest request(long expected, Long loadId, List<Node> nodes, List<Member> members) {
        return new FrameDossierRequest(expected, loadId, "Local", "s", Provenance.SPECIFIED, "", nodes, members);
    }

    private List<Node> nodes() {
        return List.of(node("N1", ground, 0, 0), node("N2", upper, 0, 3), node("N3", upper, 4, 3));
    }

    private Node node(String id, Long levelId, int x, int z) {
        return new Node(id, levelId, BigDecimal.valueOf(x), BigDecimal.ZERO, BigDecimal.valueOf(z), null);
    }

    private List<Member> members() {
        return List.of(new Member("E1", Kind.COLUMN, "N1", "N2", null, null, null),
                new Member("E2", Kind.BEAM, "N2", "N3", null, null, "Detalle T1"));
    }
}
