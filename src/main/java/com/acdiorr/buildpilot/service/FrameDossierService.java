package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.FrameDossierRequest;
import com.acdiorr.buildpilot.dto.FrameDossierRequest.Node;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.Provenance;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import com.acdiorr.buildpilot.dto.StructuralRevisionResponse;
import com.acdiorr.buildpilot.entity.FrameDossier;
import com.acdiorr.buildpilot.entity.StructuralLoadPackage;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.exception.StructuralConflictException;
import com.acdiorr.buildpilot.repository.FrameDossierRepository;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.repository.StructuralLoadPackageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FrameDossierService {
    private final StructuralRevisionService structure;
    private final ProjectRepository projects;
    private final StructuralLoadPackageRepository loadPackages;
    private final FrameDossierRepository dossiers;
    private final ObjectMapper json;

    public record Workspace(Long currentLoadPackageId, List<Version> history) {}
    public record Version(Long id, Long revisionNumber, Long structuralRevisionId, Long loadPackageId,
            String structuralSnapshotHash, String snapshotHash, Instant createdAt, boolean stale,
            String executionState, String verificationState, FrameDossierRequest input, List<String> pending) {}

    @Transactional(readOnly = true)
    public Workspace list(Long projectId, Long revisionId) {
        var revision = structure.get(projectId, revisionId);
        var currentLoadId = loadPackages.findFirstByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId)
                .map(StructuralLoadPackage::getId).orElse(null);
        var history = dossiers.findByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId);
        return new Workspace(currentLoadId, history.stream()
                .map(entry -> response(entry, revision, history.get(0).getId(), currentLoadId)).toList());
    }

    @Transactional
    public Version create(Long projectId, Long revisionId, FrameDossierRequest input) {
        projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
        var revision = structure.get(projectId, revisionId);
        if (revision.stale()) throw invalid("La captura estructural está desactualizada. Guarda una captura nueva.");
        if (revision.input().system() == SystemType.CM1) {
            throw invalid("El expediente de marcos requiere un sistema RC1 o MX1.");
        }
        var latestLoad = loadPackages.findFirstByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId).orElse(null);
        Long loadId = latestLoad == null ? null : latestLoad.getId();
        if (!Objects.equals(loadId, input.expectedLoadPackageId())) {
            throw invalid("Cambió el inventario de cargas. Recarga el expediente antes de guardar.");
        }
        long last = dossiers.findFirstByStructuralRevisionIdOrderByRevisionNumberDesc(revisionId)
                .map(FrameDossier::getRevisionNumber).orElse(0L);
        if (!Objects.equals(last, input.expectedRevision())) {
            throw invalid("Se guardó otra versión del expediente. Recarga antes de guardar.");
        }
        validate(input, revision);

        String data = structure.canonical(input);
        String loadHash = latestLoad == null ? "" : latestLoad.getSnapshotHash();
        var saved = dossiers.saveAndFlush(FrameDossier.builder()
                .structuralRevision(structure.find(projectId, revisionId)).loadPackage(latestLoad)
                .revisionNumber(last + 1).inputJson(data).createdAt(Instant.now())
                .snapshotHash(StructuralRevisionService.hash(revision.snapshotHash() + ":" + loadHash + ":frame-dossier-1:" + data))
                .build());
        return response(saved, revision, saved.getId(), loadId);
    }

    private void validate(FrameDossierRequest input, StructuralRevisionResponse revision) {
        if (revision.input().sources().stream().noneMatch(source -> source.id().equals(input.sourceId()))) {
            throw invalid("Selecciona una fuente de esta captura estructural.");
        }
        if (input.provenance() == Provenance.PRELIMINARY_ASSUMPTION
                && (input.assumptionReason() == null || input.assumptionReason().isBlank())) {
            throw invalid("Explica el motivo del supuesto preliminar.");
        }
        var levelIds = new HashSet<Long>();
        if (revision.architecture().get("levels") instanceof List<?> levels) {
            for (var level : levels) {
                if (level instanceof Map<?, ?> fields && fields.get("id") instanceof Number id) {
                    levelIds.add(id.longValue());
                }
            }
        }
        var nodes = new HashMap<String, Node>();
        for (var node : input.nodes()) {
            if (!levelIds.contains(node.levelId())) throw invalid("La planta del nodo " + node.id() + " no pertenece a la captura.");
            if (nodes.putIfAbsent(node.id(), node) != null) throw invalid("Nodo repetido: " + node.id());
        }
        var members = new HashSet<String>();
        for (var member : input.members()) {
            if (!members.add(member.id())) throw invalid("Elemento repetido: " + member.id());
            var start = nodes.get(member.startNodeId());
            var end = nodes.get(member.endNodeId());
            if (start == null || end == null) throw invalid("Selecciona dos nodos del expediente para " + member.id() + ".");
            if (start.x().compareTo(end.x()) == 0 && start.y().compareTo(end.y()) == 0 && start.z().compareTo(end.z()) == 0) {
                throw invalid("Los nodos de " + member.id() + " deben tener coordenadas distintas.");
            }
        }
    }

    private Version response(FrameDossier entry, StructuralRevisionResponse revision, Long latestId, Long currentLoadId) {
        Long loadId = entry.getLoadPackage() == null ? null : entry.getLoadPackage().getId();
        var input = json.readValue(entry.getInputJson(), FrameDossierRequest.class);
        boolean stale = revision.stale() || !entry.getId().equals(latestId) || !Objects.equals(loadId, currentLoadId);
        return new Version(entry.getId(), entry.getRevisionNumber(), revision.id(), loadId, revision.snapshotHash(),
                entry.getSnapshotHash(), entry.getCreatedAt(), stale, "NOT_RUN", "NOT_CHECKED", input, pending(input, loadId));
    }

    private List<String> pending(FrameDossierRequest input, Long loadId) {
        var pending = new ArrayList<String>();
        if (input.members().isEmpty()) pending.add("Falta registrar elementos del marco.");
        if (loadId == null) pending.add("Falta vincular un inventario de cargas.");
        for (var node : input.nodes()) {
            if (node.detailReference() == null || node.detailReference().isBlank()) {
                pending.add("Falta la referencia de detalle del nodo " + node.id() + ".");
            }
        }
        for (var member : input.members()) {
            if (member.sectionWidth() == null || member.sectionDepth() == null) {
                pending.add("Falta completar la sección de " + member.id() + ".");
            }
            if (member.detailReference() == null || member.detailReference().isBlank()) {
                pending.add("Falta la referencia de detalle de " + member.id() + ".");
            }
        }
        pending.add("Quedan pendientes los apoyos, cimentación, interacción con muros y losas y verificación del detalle.");
        pending.add("El análisis global y el método validado son necesarios para dimensionar y comprobar el marco.");
        return List.copyOf(pending);
    }

    private StructuralConflictException invalid(String message) {
        return new StructuralConflictException(message);
    }
}
