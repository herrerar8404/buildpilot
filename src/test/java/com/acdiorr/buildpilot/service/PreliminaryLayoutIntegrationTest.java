package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.PhysicalWallRequestDto;
import com.acdiorr.buildpilot.dto.ProjectLevelRequestDto;
import com.acdiorr.buildpilot.dto.ProjectRequestDto;
import com.acdiorr.buildpilot.dto.RoomRequestDto;
import com.acdiorr.buildpilot.dto.QuotationRequestDto;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import com.acdiorr.buildpilot.entity.PhysicalWall.StructuralRole;
import com.acdiorr.buildpilot.entity.RoomOpening.OpeningType;
import com.acdiorr.buildpilot.entity.enums.ProjectStatus;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import com.acdiorr.buildpilot.service.PreliminaryLayoutSelectionService.Request;
import com.acdiorr.buildpilot.service.PreliminaryLayoutService.Direction;
import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService.Rate;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class PreliminaryLayoutIntegrationTest {
    @Autowired private PreliminaryLayoutService layouts;
    @Autowired private PreliminaryLayoutSelectionService selections;
    @Autowired private PreliminaryStructuralEstimateService estimates;
    @Autowired private QuotationService quotes;
    @Autowired private QuotationStructuralEstimateService structuralQuotes;
    @Autowired private QuotationPdfService quotePdf;
    @Autowired private JdbcTemplate sql;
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

    @Test
    void savesOnlyAvailableOptionsAndReusesTheSameImmutableSelection() {
        Long sourceRoom = rooms.createRoom(project, room(ground)).getId();
        var other = room(ground);
        other.setPositionX(d("8"));
        Long protectedRoom = rooms.createRoom(project, other).getId();
        wall(sourceRoom, 1, List.of());
        Long revision = capture(1, SystemType.RC1);
        var preview = layouts.preview(project, revision, List.of(protectedRoom));

        var request = new Request(Direction.X, preview.rule(), List.of(protectedRoom));
        var saved = selections.save(project, revision, request);
        assertEquals(saved, selections.get(project, revision, saved.id()));
        assertEquals(saved, selections.save(project, revision,
                new Request(Direction.X, preview.rule(), List.of(protectedRoom, protectedRoom))));
        assertEquals(preview.alternatives().get(0), saved.snapshot().alternative());
        assertEquals(List.of(protectedRoom), saved.snapshot().keptClearRoomIds());
        assertEquals(preview.snapshotHash(), saved.structuralSnapshotHash());
        assertEquals(preview.notice(), saved.snapshot().notice());
        assertEquals(List.of(saved), selections.list(project, revision));

        var withoutRestriction = selections.save(project, revision, new Request(Direction.X, preview.rule(), List.of()));
        assertNotEquals(saved.id(), withoutRestriction.id());
        assertThrows(StructuralConflictException.class,
                () -> selections.save(project, revision, new Request(Direction.X, "older-rule", List.of())));
        assertThrows(StructuralConflictException.class,
                () -> selections.save(project, revision, new Request(Direction.X, preview.rule(), List.of(sourceRoom))));
        assertThrows(DataAccessException.class, () ->
                sql.update("UPDATE preliminary_layout_selections SET snapshot_json = '{}' WHERE id = ?", saved.id()));

        Long current = capture(1, SystemType.RC1);
        assertThrows(ResponseStatusException.class, () -> selections.get(project, current, saved.id()));
        assertTrue(selections.get(project, revision, saved.id()).stale());
        assertThrows(StructuralConflictException.class, () -> selections.save(project, revision, request));
        assertEquals(saved.selectionHash(), selections.get(project, revision, saved.id()).selectionHash());
    }

    @Test
    void pricesOnlyKnownGeometryAndKeepsTheOriginalTariffsAndPdf() throws IOException {
        Long upper = levels.create(project, new ProjectLevelRequestDto("Alta", d("3"), d("3"))).id();
        var lowerRequest = room(ground);
        lowerRequest.setName("Sala");
        var upperRequest = room(upper);
        upperRequest.setName("Estudio");
        var lowerRoom = rooms.createRoom(project, lowerRequest).getId();
        var upperRoom = rooms.createRoom(project, upperRequest).getId();
        var lowerWall = wall(lowerRoom, 1, List.of());
        var upperWall = wall(upperRoom, 1, List.of());
        Long revision = capture(2, SystemType.RC1);
        var rule = layouts.preview(project, revision, List.of()).rule();
        var chosen = selections.save(project, revision, new Request(Direction.X, rule, List.of()));
        var blank = new PreliminaryStructuralEstimateService.Request(null, null);
        assertNull(estimates.create(project, revision, chosen.id(), blank).snapshot().subtotal());

        var request = new PreliminaryStructuralEstimateService.Request(null, new Rate(d("125.25"), "Proveedor A"));
        var partial = estimates.create(project, revision, chosen.id(), request);
        assertEquals(partial.id(), estimates.create(project, revision, chosen.id(), request).id());
        assertEquals(0, d("2").compareTo(partial.snapshot().lines().get(0).quantity()));
        assertNull(partial.snapshot().lines().get(0).subtotal());
        assertEquals(0, d("8").compareTo(partial.snapshot().lines().get(1).quantity()));
        assertEquals(0, d("1002").compareTo(partial.snapshot().subtotal()));
        var allocation = partial.snapshot().beamAllocations();
        assertEquals(2, allocation.size());
        var lower = allocation.stream().filter(row -> lowerRoom.equals(row.roomId())).findFirst().orElseThrow();
        var higher = allocation.stream().filter(row -> upperRoom.equals(row.roomId())).findFirst().orElseThrow();
        assertEquals(ground, lower.levelId());
        assertEquals(upper, higher.levelId());
        assertEquals(List.of(lowerWall), lower.wallIds());
        assertEquals(List.of(upperWall), higher.wallIds());
        assertEquals(0, d("4").compareTo(lower.metres()));
        assertEquals(0, d("4").compareTo(higher.metres()));
        assertEquals(0, d("501.00").compareTo(lower.amount()));
        assertEquals(0, d("501.00").compareTo(higher.amount()));
        assertTrue(estimates.create(project, revision, chosen.id(), blank).snapshot().beamAllocations().stream()
                .allMatch(row -> row.amount() == null));
        var fullyPriced = estimates.create(project, revision, chosen.id(),
                new PreliminaryStructuralEstimateService.Request(new Rate(d("0"), "Cortesía expresa"),
                        new Rate(d("150"), "Proveedor B")));
        assertEquals(0, d("1200").compareTo(fullyPriced.snapshot().subtotal()));
        assertEquals(3, estimates.list(project, revision, chosen.id()).size());

        assertEquals("Sala", lower.roomName());
        assertEquals("Estudio · Alta", higher.location());
        lowerRequest.setName("Sala renombrada");
        assertEquals("Sala renombrada", rooms.updateRoom(lowerRoom, lowerRequest).getName());
        capture(2, SystemType.RC1);
        assertThrows(StructuralConflictException.class, () -> estimates.create(project, revision, chosen.id(), request));
        var historical = estimates.get(project, revision, chosen.id(), partial.id());
        assertTrue(historical.stale());
        assertEquals(partial.snapshot(), historical.snapshot());
        assertThrows(DataAccessException.class, () ->
                sql.update("UPDATE preliminary_structural_estimates SET snapshot_json = '{}' WHERE id = ?", partial.id()));
        try (var document = new PdfDocument(new PdfReader(new ByteArrayInputStream(PreliminaryStructuralEstimatePdf.generate(historical))))) {
            var contents = PdfTextExtractor.getTextFromPage(document.getFirstPage()).replaceAll("\\s+", " ");
            assertTrue(contents.contains("Requiere revisión estructural antes de construir."));
            assertTrue(contents.contains("Captura desactualizada"));
            assertTrue(contents.contains("Proveedor A"));
            assertTrue(contents.contains("1002"));
            assertTrue(contents.contains("Sala · "));
            assertFalse(contents.contains("Sala renombrada"));
            assertTrue(contents.contains("Estudio · Alta"));
            assertTrue(contents.contains("501.00 MXN"));
        }
    }

    @Test
    void combinesReviewedScopeWithoutAlteringContractorTotalAndSuspendsOnChanges() throws IOException {
        wall(rooms.createRoom(project, room(ground)).getId(), 1, List.of());
        Long revision = capture(1, SystemType.RC1);
        var rule = layouts.preview(project, revision, List.of()).rule();
        var selection = selections.save(project, revision, new Request(Direction.X, rule, List.of()));
        var estimate = estimates.create(project, revision, selection.id(),
                new PreliminaryStructuralEstimateService.Request(null, new Rate(d("125"), "Proveedor A")));
        var draft = quotes.createQuotation(project, commercial("900"));
        var candidate = structuralQuotes.candidate(project, estimate.id(), draft);
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), null, false, candidate.basis()), quotes::getByProject));
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), null, true, "old-preview"), quotes::getByProject));

        var linked = structuralQuotes.change(project, new QuotationStructuralEstimateService.Change(
                estimate.id(), null, true, candidate.basis()), quotes::getByProject);
        assertEquals(0, d("900").compareTo(linked.getTotalCost()));
        assertEquals(0, d("1400").compareTo(linked.getStructuralEstimate().planningTotal()));
        try (var document = new PdfDocument(new PdfReader(new ByteArrayInputStream(quotePdf.generateQuotationPdf(project))))) {
            StringBuilder text = new StringBuilder();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                text.append(PdfTextExtractor.getTextFromPage(document.getPage(page))).append(' ');
            }
            assertTrue(text.toString().replaceAll("\\s+", " ").contains("Requiere revisión estructural antes de construir."));
            assertTrue(text.toString().contains("1400.00"));
        }

        var changed = quotes.updateQuotation(draft.getId(), commercial("1100"));
        assertEquals(QuotationStructuralEstimateService.Status.REVIEW_SCOPE, changed.getStructuralEstimate().status());
        assertNull(changed.getStructuralEstimate().planningTotal());
        var reviewed = structuralQuotes.candidate(project, estimate.id(), changed);
        assertEquals(0, d("1600").compareTo(structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), estimate.id(), true, reviewed.basis()),
                quotes::getByProject).getStructuralEstimate().planningTotal()));
        capture(1, SystemType.RC1);
        var stale = quotes.getByProject(project).getStructuralEstimate();
        assertEquals(QuotationStructuralEstimateService.Status.STALE_PLAN, stale.status());
        assertNull(stale.planningTotal());
        assertNull(structuralQuotes.change(project, new QuotationStructuralEstimateService.Change(
                null, estimate.id(), false, null), quotes::getByProject).getStructuralEstimate());
    }

    @Test
    void subtractsOnlyReviewedOverlapFromPlanningAndNeverChangesTheCommercialCharge() throws IOException {
        wall(rooms.createRoom(project, room(ground)).getId(), 1, List.of());
        Long revision = capture(1, SystemType.RC1);
        var rule = layouts.preview(project, revision, List.of()).rule();
        var selection = selections.save(project, revision, new Request(Direction.X, rule, List.of()));
        var estimate = estimates.create(project, revision, selection.id(),
                new PreliminaryStructuralEstimateService.Request(new Rate(d("100"), "Columnas"),
                        new Rate(d("125"), "Trabes")));
        var draft = quotes.createQuotation(project, commercial("900"));
        var candidate = structuralQuotes.candidate(project, estimate.id(), draft);
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), null, true, candidate.basis(), List.of(2)),
                quotes::getByProject));
        var partial = structuralQuotes.change(project, new QuotationStructuralEstimateService.Change(
                estimate.id(), null, true, candidate.basis(), List.of(0)), quotes::getByProject);
        assertEquals(0, d("900").compareTo(partial.getTotalCost()));
        assertEquals(0, d("1400").compareTo(partial.getStructuralEstimate().planningTotal()));
        assertEquals(List.of(0), quotes.getByProject(project).getStructuralEstimate().excludedLines());
        try (var document = new PdfDocument(new PdfReader(new ByteArrayInputStream(quotePdf.generateQuotationPdf(project))))) {
            var text = new StringBuilder();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                text.append(PdfTextExtractor.getTextFromPage(document.getPage(page))).append(' ');
            }
            assertTrue(text.toString().replaceAll("\\s+", " ").contains("Ya contemplada en la cotización; no se suma."));
        }
        var reviewed = structuralQuotes.candidate(project, estimate.id(), partial);
        assertEquals(List.of(0), reviewed.excludedLines());
        var all = structuralQuotes.change(project, new QuotationStructuralEstimateService.Change(
                estimate.id(), estimate.id(), true, reviewed.basis(), List.of(0, 1)), quotes::getByProject);
        assertEquals(QuotationStructuralEstimateService.Status.COMMERCIAL_ONLY, all.getStructuralEstimate().status());
        assertEquals(0, d("900").compareTo(all.getStructuralEstimate().planningTotal()));
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), estimate.id(), true, reviewed.basis(), List.of()),
                quotes::getByProject));
        var changed = quotes.updateQuotation(draft.getId(), commercial("1100"));
        assertEquals(QuotationStructuralEstimateService.Status.REVIEW_SCOPE, changed.getStructuralEstimate().status());
        assertNull(changed.getStructuralEstimate().planningTotal());
        assertEquals(List.of(0, 1), changed.getStructuralEstimate().excludedLines());
    }

    @Test
    void coversOneFrozenBeamAllocationAndPreservesCommercialScope() throws IOException {
        Long upper = levels.create(project, new ProjectLevelRequestDto("Alta", d("3"), d("3"))).id();
        var lowerRequest = room(ground);
        lowerRequest.setName("Sala");
        var upperRequest = room(upper);
        upperRequest.setName("Estudio");
        wall(rooms.createRoom(project, lowerRequest).getId(), 1, List.of());
        wall(rooms.createRoom(project, upperRequest).getId(), 1, List.of());
        Long revision = capture(2, SystemType.RC1);
        var rule = layouts.preview(project, revision, List.of()).rule();
        var selection = selections.save(project, revision, new Request(Direction.X, rule, List.of()));
        var estimate = estimates.create(project, revision, selection.id(),
                new PreliminaryStructuralEstimateService.Request(null, new Rate(d("125.25"), "Proveedor")));
        var draft = quotes.createQuotation(project, commercial("900"));
        var candidate = structuralQuotes.candidate(project, estimate.id(), draft);
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), null, true, candidate.basis(), List.of(), List.of(2)),
                quotes::getByProject));
        var unpriced = estimates.create(project, revision, selection.id(),
                new PreliminaryStructuralEstimateService.Request(null, null));
        var unpricedCandidate = structuralQuotes.candidate(project, unpriced.id(), draft);
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(unpriced.id(), null, true, unpricedCandidate.basis(), List.of(), List.of(0)),
                quotes::getByProject));
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), null, true, unpricedCandidate.basis(), List.of(), List.of(0)),
                quotes::getByProject));
        var partial = structuralQuotes.change(project, new QuotationStructuralEstimateService.Change(
                estimate.id(), null, true, candidate.basis(), List.of(), List.of(0, 0)), quotes::getByProject);
        assertEquals(0, d("900").compareTo(partial.getTotalCost()));
        assertEquals(0, d("1401").compareTo(partial.getStructuralEstimate().planningTotal()));
        assertEquals(List.of(0), quotes.getByProject(project).getStructuralEstimate().excludedBeamAllocations());
        try (var document = new PdfDocument(new PdfReader(new ByteArrayInputStream(quotePdf.generateQuotationPdf(project))))) {
            var text = new StringBuilder();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                text.append(PdfTextExtractor.getTextFromPage(document.getPage(page))).append(' ');
            }
            var contents = text.toString().replaceAll("\\s+", " ");
            assertTrue(contents.contains("Conciliación parcial de trabes por espacio"));
            assertTrue(contents.contains("501.00 MXN · Ya contemplada"), contents);
            assertTrue(contents.contains("Estudio · Alta · 501.00 MXN · Se considera"), contents);
            assertTrue(contents.contains("1401.00"));
        }
        var reviewed = structuralQuotes.candidate(project, estimate.id(), partial);
        assertEquals(List.of(0), reviewed.excludedBeamAllocations());
        var changed = quotes.updateQuotation(draft.getId(), commercial("1100"));
        assertEquals(QuotationStructuralEstimateService.Status.REVIEW_SCOPE, changed.getStructuralEstimate().status());
        assertNull(changed.getStructuralEstimate().planningTotal());
        assertThrows(StructuralConflictException.class, () -> structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), estimate.id(), true, reviewed.basis(), List.of(), List.of(1)),
                quotes::getByProject));
        var current = structuralQuotes.candidate(project, estimate.id(), changed);
        var reconfirmed = structuralQuotes.change(project,
                new QuotationStructuralEstimateService.Change(estimate.id(), estimate.id(), true, current.basis()), quotes::getByProject);
        assertEquals(0, d("1601").compareTo(reconfirmed.getStructuralEstimate().planningTotal()));
        var finalReview = structuralQuotes.candidate(project, estimate.id(), reconfirmed);
        var covered = structuralQuotes.change(project, new QuotationStructuralEstimateService.Change(
                estimate.id(), estimate.id(), true, finalReview.basis(), List.of(0, 1), List.of(0, 1)), quotes::getByProject);
        assertEquals(QuotationStructuralEstimateService.Status.COMMERCIAL_ONLY, covered.getStructuralEstimate().status());
        assertEquals(0, d("1100").compareTo(covered.getStructuralEstimate().planningTotal()));
        assertTrue(covered.getStructuralEstimate().excludedBeamAllocations().isEmpty());
    }

    private QuotationRequestDto commercial(String labor) {
        return QuotationRequestDto.builder().laborCost(d(labor)).indirectCost(d("0")).profitMargin(d("0")).build();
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
