package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.QuotationResponseDto;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.Objects;
import java.util.function.Function;

@Service
public class QuotationStructuralEstimateService {
    private final JdbcTemplate sql;
    private final ProjectRepository projects;
    private final PreliminaryStructuralEstimateService estimates;
    private final StructuralRevisionService revisions;
    private final QuotationDetailService details;

    public QuotationStructuralEstimateService(JdbcTemplate sql, ProjectRepository projects,
            @Lazy PreliminaryStructuralEstimateService estimates, @Lazy StructuralRevisionService revisions,
            QuotationDetailService details) {
        this.sql = sql;
        this.projects = projects;
        this.estimates = estimates;
        this.revisions = revisions;
        this.details = details;
    }

    public record Change(@Positive Long estimateId, @Positive Long expectedEstimateId, boolean confirmSeparateScope,
            @Size(max = 64) String basis, @Size(max = 100) List<Integer> excludedLines) {
        public Change(Long estimateId, Long expectedEstimateId, boolean confirmSeparateScope, String basis) {
            this(estimateId, expectedEstimateId, confirmSeparateScope, basis, null);
        }
    }

    public record Candidate(PreliminaryStructuralEstimateService.Estimate estimate, Long expectedEstimateId, String basis,
                            List<Integer> excludedLines, BigDecimal commercialTotal) {}

    public enum Status { INCLUDED, NO_RATES, COMMERCIAL_ONLY, REVIEW_SCOPE, STALE_PLAN }

    public record Summary(PreliminaryStructuralEstimateService.Estimate estimate, Status status, BigDecimal planningTotal,
                          List<Integer> excludedLines) {
        public Summary {
            excludedLines = excludedLines == null ? List.of() : List.copyOf(excludedLines);
        }
        public Summary forRestoredScope() {
            return new Summary(estimate, status == Status.STALE_PLAN ? status : Status.REVIEW_SCOPE, null, excludedLines);
        }
    }

    private record Attachment(Long estimateId, Long revisionId, Long selectionId, String reviewedBasis, List<Integer> excludedLines) {}

    private Attachment attachment(Long quoteId) {
        return sql.query("""
                SELECT e.id, s.structural_revision_id, s.id AS selection_id, a.reviewed_basis, array_to_string(a.excluded_lines, ',') AS excluded_lines
                FROM quotation_structural_estimates a
                JOIN preliminary_structural_estimates e ON e.id = a.estimate_id
                JOIN preliminary_layout_selections s ON s.id = e.selection_id
                WHERE a.quotation_id = ?
                """, (row, index) -> new Attachment(row.getLong("id"), row.getLong("structural_revision_id"),
                row.getLong("selection_id"), row.getString("reviewed_basis"), decode(row.getString("excluded_lines"))), quoteId).stream().findFirst().orElse(null);
    }

    public QuotationResponseDto present(Long projectId, QuotationResponseDto quote) {
        var linked = attachment(quote.getId());
        if (linked == null) return quote;

        var estimate = estimates.get(projectId, linked.revisionId(), linked.selectionId(), linked.estimateId());
        var status = Status.REVIEW_SCOPE;
        BigDecimal total = null;
        if (estimate.stale()) {
            status = Status.STALE_PLAN;
        } else if (Objects.equals(linked.reviewedBasis(), basis(projectId, quote))) {
            var lines = estimate.snapshot().lines();
            if (linked.excludedLines().size() == lines.size()) {
                status = Status.COMMERCIAL_ONLY;
                total = quote.getTotalCost();
            } else {
                var priced = IntStream.range(0, lines.size()).filter(i -> !linked.excludedLines().contains(i))
                        .mapToObj(i -> lines.get(i).subtotal()).filter(Objects::nonNull).reduce(BigDecimal::add);
                status = priced.isEmpty() ? Status.NO_RATES : Status.INCLUDED;
                if (priced.isPresent()) total = quote.getTotalCost().add(priced.orElseThrow());
            }
        }
        quote.setStructuralEstimate(new Summary(estimate, status, total, linked.excludedLines()));
        return quote;
    }

    public Candidate candidate(Long projectId, Long estimateId, QuotationResponseDto quote) {
        var current = quote.getStructuralEstimate();
        return new Candidate(requireCurrentEstimate(projectId, estimateId),
                current == null ? null : current.estimate().id(), reviewToken(basis(projectId, quote), current),
                current == null || !Objects.equals(current.estimate().id(), estimateId) ? List.of() : current.excludedLines(),
                quote.getTotalCost());
    }

    @Transactional
    public QuotationResponseDto change(Long projectId, Change change, Function<Long, QuotationResponseDto> loadQuote) {
        projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
        var quote = loadQuote.apply(projectId);
        var current = quote.getStructuralEstimate();
        if (!Objects.equals(change.expectedEstimateId(), current == null ? null : current.estimate().id())) {
            throw new StructuralConflictException("Cambió el presupuesto vinculado. Recarga la cotización.");
        }
        if (change.estimateId() == null) {
            sql.update("DELETE FROM quotation_structural_estimates WHERE quotation_id = ?", quote.getId());
            quote.setStructuralEstimate(null);
            return quote;
        }
        if (!change.confirmSeparateScope()) {
            throw new StructuralConflictException("Confirma que las partidas sin marcar no están ya contempladas en la cotización.");
        }
        var estimate = requireCurrentEstimate(projectId, change.estimateId());
        var excluded = change.excludedLines();
        // Older clients reconfirm the existing selection rather than accidentally dropping exclusions.
        if (excluded == null) {
            excluded = current != null && Objects.equals(current.estimate().id(), change.estimateId())
                    ? current.excludedLines() : List.of();
        }
        int count = estimate.snapshot().lines().size();
        if (excluded.stream().anyMatch(i -> i == null || i < 0 || i >= count)) {
            throw new StructuralConflictException("Una partida excluida no pertenece a este presupuesto.");
        }
        String storedLines = excluded.stream().distinct().sorted().map(String::valueOf).collect(Collectors.joining(","));
        String currentBasis = basis(projectId, quote);
        if (!Objects.equals(change.basis(), reviewToken(currentBasis, current))) {
            throw new StructuralConflictException("Cambió el alcance comercial o la selección de partidas. Vuelve a revisar la integración.");
        }
        sql.update("""
                INSERT INTO quotation_structural_estimates(quotation_id, estimate_id, reviewed_basis, excluded_lines)
                VALUES (?, ?, ?, string_to_array(?, ',')::integer[])
                ON CONFLICT (quotation_id) DO UPDATE SET estimate_id = EXCLUDED.estimate_id,
                    reviewed_basis = EXCLUDED.reviewed_basis, excluded_lines = EXCLUDED.excluded_lines
                """, quote.getId(), change.estimateId(), currentBasis, storedLines);
        return present(projectId, quote);
    }

    private PreliminaryStructuralEstimateService.Estimate requireCurrentEstimate(Long projectId, Long estimateId) {
        var source = sql.query("""
                SELECT s.structural_revision_id, s.id AS selection_id
                FROM preliminary_structural_estimates e
                JOIN preliminary_layout_selections s ON s.id = e.selection_id
                JOIN structural_revisions r ON r.id = s.structural_revision_id
                WHERE e.id = ? AND r.project_id = ?
                """, (row, index) -> new Attachment(estimateId, row.getLong("structural_revision_id"),
                row.getLong("selection_id"), null, List.of()), estimateId, projectId).stream().findFirst()
                .orElseThrow(() -> new StructuralConflictException("El presupuesto no pertenece a este proyecto."));
        var estimate = estimates.get(projectId, source.revisionId(), source.selectionId(), source.estimateId());
        if (estimate.stale()) {
            throw new StructuralConflictException("El presupuesto estructural usa un plano desactualizado.");
        }
        return estimate;
    }

    private String reviewToken(String scope, Summary current) {
        return StructuralRevisionService.hash(revisions.canonical(Arrays.asList(scope,
                current == null ? null : current.estimate().id(), current == null ? List.of() : current.excludedLines())));
    }

    private static List<Integer> decode(String indexes) {
        return indexes == null || indexes.isEmpty() ? List.of()
                : Arrays.stream(indexes.split(",")).map(Integer::valueOf).toList();
    }

    private String basis(Long projectId, QuotationResponseDto quote) {
        var inventory = quote.getCoverageScope() == null && quote.getCommercialSettings() == null
                ? details.getRooms(projectId) : quote.getCoverageInventory();
        return StructuralRevisionService.hash(revisions.canonical(Arrays.asList(quote.getCoverageScope(),
                inventory, quote.getCommercialSettings(), quote.getLaborCost(), quote.getTotalCost())));
    }
}
