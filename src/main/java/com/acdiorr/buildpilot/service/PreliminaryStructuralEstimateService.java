package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.service.PreliminaryLayoutSelectionService.Saved;
import com.acdiorr.buildpilot.service.PreliminaryLayoutService.Beam;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PreliminaryStructuralEstimateService {
    private final PreliminaryLayoutSelectionService selections;
    private final StructuralRevisionService revisions;
    private final ProjectRepository projects;
    private final JdbcTemplate sql;
    private final ObjectMapper json;

    public record Rate(@NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotBlank @Size(max = 200) String source) {}

    public record Request(@Valid Rate columnRate, @Valid Rate beamRate) {}

    public record Line(String label, String unit, BigDecimal quantity, Rate rate, BigDecimal subtotal) {}

    public record Snapshot(String rule, String notice, String currency, List<Line> lines, BigDecimal subtotal,
            List<String> pending) {}

    public record Estimate(long id, long selectionId, long revisionNumber, String selectionHash, String snapshotHash,
            Instant createdAt, boolean stale, Snapshot snapshot) {}

    @Transactional(readOnly = true)
    public List<Estimate> list(Long projectId, Long revisionId, Long selectionId) {
        var selection = selections.get(projectId, revisionId, selectionId);
        return sql.query("SELECT * FROM preliminary_structural_estimates WHERE selection_id = ? ORDER BY id DESC",
                (row, index) -> read(row, selection), selectionId);
    }

    @Transactional(readOnly = true)
    public Estimate get(Long projectId, Long revisionId, Long selectionId, Long estimateId) {
        var selection = selections.get(projectId, revisionId, selectionId);
        return sql.query("SELECT * FROM preliminary_structural_estimates WHERE selection_id = ? AND id = ?",
                (row, index) -> read(row, selection), selectionId, estimateId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el presupuesto preliminar."));
    }

    @Transactional
    public Estimate create(Long projectId, Long revisionId, Long selectionId, Request request) {
        projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
        var selection = selections.get(projectId, revisionId, selectionId);
        if (selection.stale()) {
            throw new StructuralConflictException("El plano de la alternativa está desactualizado. Guarda una alternativa vigente.");
        }

        var alternative = selection.snapshot().alternative();
        var length = alternative.beamAxes().stream().map(this::beamLength).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(4, RoundingMode.HALF_UP);
        var lines = List.of(
                line("Ejes de columna (todas las plantas)", "eje", BigDecimal.valueOf(alternative.columnAxes().size()), request.columnRate()),
                line("Ejes de trabe (longitud en planta)", "m", length, request.beamRate()));
        var subtotal = lines.stream().map(Line::subtotal).filter(java.util.Objects::nonNull).reduce(BigDecimal::add).orElse(null);
        var snapshot = new Snapshot("geometry-unit-rates-v1", selection.snapshot().notice(), "MXN", lines, subtotal,
                List.of("Quedan por definir secciones, volumen de concreto y despiece de acero.",
                        "Apoyos, cimentación, losas, conexiones e impuestos quedan fuera del subtotal.",
                        "Las tarifas registradas corresponden al alcance indicado por su fuente."));
        String data = revisions.canonical(snapshot);
        String hash = StructuralRevisionService.hash(selection.selectionHash() + ":preliminary-estimate-1:" + data);
        sql.update("""
                INSERT INTO preliminary_structural_estimates(selection_id, snapshot_hash, snapshot_json)
                VALUES (?, ?, ?) ON CONFLICT (selection_id, snapshot_hash) DO NOTHING
                """, selectionId, hash, data);
        return sql.queryForObject("SELECT * FROM preliminary_structural_estimates WHERE selection_id = ? AND snapshot_hash = ?",
                (row, index) -> read(row, selection), selectionId, hash);
    }

    private Line line(String label, String unit, BigDecimal quantity, Rate rate) {
        var normalized = rate == null ? null : new Rate(rate.amount().setScale(2), rate.source().strip());
        return new Line(label, unit, quantity, normalized,
                normalized == null ? null : quantity.multiply(normalized.amount()).setScale(2, RoundingMode.HALF_UP));
    }

    private BigDecimal beamLength(Beam beam) {
        var axis = beam.axis();
        var dx = axis.end().x().subtract(axis.start().x());
        var dy = axis.end().y().subtract(axis.start().y());
        return dx.multiply(dx).add(dy.multiply(dy)).sqrt(MathContext.DECIMAL128)
                .multiply(BigDecimal.valueOf(beam.sourceWalls().size()));
    }

    private Estimate read(ResultSet row, Saved selection) throws SQLException {
        return new Estimate(row.getLong("id"), selection.id(), selection.revisionNumber(), selection.selectionHash(),
                row.getString("snapshot_hash"), row.getTimestamp("created_at").toInstant(), selection.stale(),
                json.readValue(row.getString("snapshot_json"), Snapshot.class));
    }
}
