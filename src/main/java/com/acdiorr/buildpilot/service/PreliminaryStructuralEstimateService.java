package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.FloorPlanResponseDto;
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
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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

    public record BeamAllocation(Long levelId, Long roomId, BigDecimal metres, List<Long> wallIds, BigDecimal amount, String roomName, String levelName) {
        public String location() {
            if (roomId == null) return "Proyecto (sin espacio asignado)";
            return (roomName == null ? "Espacio #" + roomId : roomName)
                    + " · " + (levelName == null ? "Nivel #" + levelId : levelName);
        }
    }

    public record Snapshot(String rule, String notice, String currency, List<Line> lines, BigDecimal subtotal,
            List<String> pending, List<BeamAllocation> beamAllocations) {
        public Snapshot {
            beamAllocations = beamAllocations == null ? List.of() : List.copyOf(beamAllocations);
        }
    }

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
        var revision = revisions.get(projectId, revisionId);
        var plan = json.convertValue(revision.architecture(), FloorPlanResponseDto.class);
        var allocations = allocateBeams(alternative.beamAxes(), plan, revision.analysisContext().get("planLabels"));
        var length = allocations.stream().map(BeamAllocation::metres).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(4, RoundingMode.UNNECESSARY);
        var lines = List.of(
                line("Ejes de columna (todas las plantas)", "eje", BigDecimal.valueOf(alternative.columnAxes().size()), request.columnRate()),
                line("Ejes de trabe (longitud en planta)", "m", length, request.beamRate()));
        var subtotal = lines.stream().map(Line::subtotal).filter(java.util.Objects::nonNull).reduce(BigDecimal::add).orElse(null);
        var snapshot = new Snapshot("geometry-unit-rates-v1", selection.snapshot().notice(), "MXN", lines, subtotal,
                List.of("Quedan por definir secciones, volumen de concreto y despiece de acero.",
                        "Apoyos, cimentación, losas, conexiones e impuestos quedan fuera del subtotal.",
                        "Las tarifas registradas corresponden al alcance indicado por su fuente."), priceBeamAllocations(allocations, request.beamRate()));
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

    private record Location(Long levelId, Long roomId) {}
    private record WallKey(Long levelId, Long wallId) {}
    private record Segment(Long wallId, BigDecimal length) {}

    private List<BeamAllocation> allocateBeams(List<Beam> beams, FloorPlanResponseDto plan, Object labels) {
        var owners = new java.util.HashMap<WallKey, Location>();
        if (plan.getRooms() != null) for (var room : plan.getRooms()) {
            if (room.getWalls() == null || room.getLevelId() == null) continue;
            for (var wall : room.getWalls()) {
                // A shared wall appears twice; only the saved owner is responsible.
                if (room.getId().equals(wall.ownerRoomId())) {
                    owners.put(new WallKey(room.getLevelId(), wall.id()), new Location(room.getLevelId(), room.getId()));
                }
            }
        }
        var fallback = new Location(null, null);
        var groups = new TreeMap<Location, List<Segment>>(Comparator
                .comparing(Location::levelId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Location::roomId, Comparator.nullsLast(Comparator.naturalOrder())));
        for (var beam : beams) {
            var axis = beam.axis();
            // The selected rule includes only orthogonal axes; coordinate differences are exact.
            var length = axis.end().x().subtract(axis.start().x()).abs()
                    .add(axis.end().y().subtract(axis.start().y()).abs());
            for (var wall : beam.sourceWalls()) {
                var location = owners.getOrDefault(new WallKey(wall.levelId(), wall.wallId()), fallback);
                groups.computeIfAbsent(location, ignored -> new ArrayList<>()).add(new Segment(wall.wallId(), length));
            }
        }
        var result = new ArrayList<BeamAllocation>();
        BigDecimal accumulated = BigDecimal.ZERO;
        BigDecimal rounded = BigDecimal.ZERO;
        for (var group : groups.entrySet()) {
            var segments = group.getValue();
            accumulated = segments.stream().map(Segment::length).reduce(accumulated, BigDecimal::add);
            var next = accumulated.setScale(4, RoundingMode.HALF_UP);
            var location = group.getKey();
            result.add(new BeamAllocation(location.levelId(), location.roomId(), next.subtract(rounded),
                    segments.stream().map(Segment::wallId).distinct().sorted().toList(), null,
                    label(labels, "rooms", location.roomId()), label(labels, "levels", location.levelId())));
            rounded = next;
        }
        return result;
    }

    private static String label(Object labels, String group, Long id) {
        if (id != null && labels instanceof Map<?, ?> byGroup && byGroup.get(group) instanceof Map<?, ?> names
                && names.get(id.toString()) instanceof String name && !name.isBlank()) return name;
        return null;
    }

    static List<BeamAllocation> priceBeamAllocations(List<BeamAllocation> rows, Rate rate) {
        if (rate == null) return rows;
        var priced = new ArrayList<BeamAllocation>();
        BigDecimal metres = BigDecimal.ZERO;
        BigDecimal previous = BigDecimal.ZERO;
        // Differences of rounded cumulative amounts reconcile to the aggregate beam line exactly.
        for (var row : rows) {
            metres = metres.add(row.metres());
            var current = metres.multiply(rate.amount()).setScale(2, RoundingMode.HALF_UP);
            priced.add(new BeamAllocation(row.levelId(), row.roomId(), row.metres(), row.wallIds(),
                    current.subtract(previous), row.roomName(), row.levelName()));
            previous = current;
        }
        return priced;
    }

    private Estimate read(ResultSet row, Saved selection) throws SQLException {
        return new Estimate(row.getLong("id"), selection.id(), selection.revisionNumber(), selection.selectionHash(),
                row.getString("snapshot_hash"), row.getTimestamp("created_at").toInstant(), selection.stale(),
                json.readValue(row.getString("snapshot_json"), Snapshot.class));
    }
}
