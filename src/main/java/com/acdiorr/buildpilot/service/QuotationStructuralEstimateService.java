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
            @Size(max = 64) String basis) {}

    public record Candidate(PreliminaryStructuralEstimateService.Estimate estimate, Long expectedEstimateId, String basis) {}

    public enum Status { INCLUDED, NO_RATES, REVIEW_SCOPE, STALE_PLAN }

    public record Summary(PreliminaryStructuralEstimateService.Estimate estimate, Status status, BigDecimal planningTotal) {
        public Summary forRestoredScope() {
            return new Summary(estimate, status == Status.STALE_PLAN ? status : Status.REVIEW_SCOPE, null);
        }
    }

    private record Attachment(Long estimateId, Long revisionId, Long selectionId, String reviewedBasis) {}

    private Attachment attachment(Long quoteId) {
        return sql.query("""
                SELECT e.id, s.structural_revision_id, s.id AS selection_id, a.reviewed_basis
                FROM quotation_structural_estimates a
                JOIN preliminary_structural_estimates e ON e.id = a.estimate_id
                JOIN preliminary_layout_selections s ON s.id = e.selection_id
                WHERE a.quotation_id = ?
                """, (row, index) -> new Attachment(row.getLong("id"), row.getLong("structural_revision_id"),
                row.getLong("selection_id"), row.getString("reviewed_basis")), quoteId).stream().findFirst().orElse(null);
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
            status = estimate.snapshot().subtotal() == null ? Status.NO_RATES : Status.INCLUDED;
            if (status == Status.INCLUDED) total = quote.getTotalCost().add(estimate.snapshot().subtotal());
        }
        quote.setStructuralEstimate(new Summary(estimate, status, total));
        return quote;
    }

    public Candidate candidate(Long projectId, Long estimateId, QuotationResponseDto quote) {
        var current = quote.getStructuralEstimate();
        return new Candidate(requireCurrentEstimate(projectId, estimateId),
                current == null ? null : current.estimate().id(), basis(projectId, quote));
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
            throw new StructuralConflictException("Confirma que las partidas estructurales quedan fuera del alcance comercial cotizado.");
        }
        requireCurrentEstimate(projectId, change.estimateId());
        String currentBasis = basis(projectId, quote);
        if (!Objects.equals(change.basis(), currentBasis)) {
            throw new StructuralConflictException("Cambió el alcance comercial. Vuelve a revisar la integración.");
        }
        sql.update("""
                INSERT INTO quotation_structural_estimates(quotation_id, estimate_id, reviewed_basis) VALUES (?, ?, ?)
                ON CONFLICT (quotation_id) DO UPDATE SET estimate_id = EXCLUDED.estimate_id, reviewed_basis = EXCLUDED.reviewed_basis
                """, quote.getId(), change.estimateId(), currentBasis);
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
                row.getLong("selection_id"), null), estimateId, projectId).stream().findFirst()
                .orElseThrow(() -> new StructuralConflictException("El presupuesto no pertenece a este proyecto."));
        var estimate = estimates.get(projectId, source.revisionId(), source.selectionId(), source.estimateId());
        if (estimate.stale()) {
            throw new StructuralConflictException("El presupuesto estructural usa un plano desactualizado.");
        }
        return estimate;
    }

    private String basis(Long projectId, QuotationResponseDto quote) {
        var inventory = quote.getCoverageScope() == null && quote.getCommercialSettings() == null
                ? details.getRooms(projectId) : quote.getCoverageInventory();
        return StructuralRevisionService.hash(revisions.canonical(Arrays.asList(quote.getCoverageScope(),
                inventory, quote.getCommercialSettings(), quote.getLaborCost(), quote.getTotalCost())));
    }
}
