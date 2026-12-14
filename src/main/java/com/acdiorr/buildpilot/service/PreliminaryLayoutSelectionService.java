package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.entity.PreliminaryLayoutSelection;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import com.acdiorr.buildpilot.repository.PreliminaryLayoutSelectionRepository;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.service.PreliminaryLayoutService.Alternative;
import com.acdiorr.buildpilot.service.PreliminaryLayoutService.Direction;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PreliminaryLayoutSelectionService {
    private final PreliminaryLayoutService layouts;
    private final StructuralRevisionService revisions;
    private final PreliminaryLayoutSelectionRepository selections;
    private final ProjectRepository projects;
    private final ObjectMapper json;

    public record Request(@NotNull Direction direction, @NotBlank @Size(max = 80) String rule,
            @NotNull @Size(max = 30) List<@NotNull @Positive Long> keptClearRoomIds) {}

    public record Snapshot(String rule, String notice, List<Long> keptClearRoomIds, Alternative alternative,
            List<String> findings, List<String> pending) {}

    public record Saved(Long id, Long structuralRevisionId, Long revisionNumber, String structuralSnapshotHash,
            String selectionHash, Instant createdAt, boolean stale, Snapshot snapshot) {}

    @Transactional(readOnly = true)
    public List<Saved> list(Long projectId, Long revisionId) {
        var revision = revisions.get(projectId, revisionId);
        return selections.findByStructuralRevisionIdOrderByIdDesc(revisionId).stream()
                .map(entry -> response(entry, revision.stale())).toList();
    }

    @Transactional(readOnly = true)
    public Saved get(Long projectId, Long revisionId, Long selectionId) {
        var revision = revisions.get(projectId, revisionId);
        return selections.findByStructuralRevisionIdAndId(revisionId, selectionId)
                .map(entry -> response(entry, revision.stale()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la alternativa guardada."));
    }

    @Transactional
    public Saved save(Long projectId, Long revisionId, Request request) {
        projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
        var preview = layouts.preview(projectId, revisionId, request.keptClearRoomIds());
        if (preview.stale()) throw conflict("La captura está desactualizada. Genera las alternativas desde una captura vigente.");
        if (!preview.rule().equals(request.rule())) throw conflict("Cambió la regla del anteproyecto. Recalcula las alternativas.");
        var alternative = preview.alternatives().stream()
                .filter(option -> option.direction() == request.direction()).findFirst()
                .orElseThrow(() -> conflict("La alternativa no está disponible con los espacios libres seleccionados."));

        var snapshot = new Snapshot(preview.rule(), preview.notice(), preview.keptClearRoomIds(),
                alternative, preview.findings(), preview.pending());
        var data = revisions.canonical(snapshot);
        var hash = StructuralRevisionService.hash(preview.snapshotHash() + ":layout-selection-1:" + data);
        var selection = selections.findByStructuralRevisionIdAndSelectionHash(revisionId, hash)
                .orElseGet(() -> selections.saveAndFlush(PreliminaryLayoutSelection.builder()
                        .structuralRevision(revisions.find(projectId, revisionId)).selectionHash(hash)
                        .snapshotJson(data).createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS)).build()));
        return response(selection, false);
    }

    private Saved response(PreliminaryLayoutSelection entry, boolean stale) {
        var revision = entry.getStructuralRevision();
        return new Saved(entry.getId(), revision.getId(), revision.getRevisionNumber(), revision.getSnapshotHash(),
                entry.getSelectionHash(), entry.getCreatedAt(), stale, json.readValue(entry.getSnapshotJson(), Snapshot.class));
    }

    private StructuralConflictException conflict(String message) {
        return new StructuralConflictException(message);
    }
}
