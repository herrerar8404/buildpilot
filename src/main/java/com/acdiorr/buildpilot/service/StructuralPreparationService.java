package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.FloorPlanResponseDto;
import com.acdiorr.buildpilot.dto.HorizontalSurfaceResponseDto;
import com.acdiorr.buildpilot.dto.ProjectLevelResponseDto;
import com.acdiorr.buildpilot.dto.PhysicalWallGeometryDto;
import com.acdiorr.buildpilot.entity.HorizontalSurface;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StructuralPreparationService {
    private final StructuralRevisionService structure;
    private final StructuralLoadService loads;
    private final ObjectMapper json;

    public record Level(Long id, int levelIndex, BigDecimal elevation, int roomCount, List<Long> wallIds) {}
    public record Face(Long levelId, HorizontalSurface.Component face) {}
    public record Surface(Long id, HorizontalSurface.Kind kind, BigDecimal elevation, List<Face> faces) {}
    public record LoadInventory(Long id, Long revisionNumber, String snapshotHash,
            int loadCount, int caseCount, List<String> emptyCaseIds, int combinationCount) {}
    public record Report(Long structuralRevisionNumber, String structuralSnapshotHash, boolean stale,
            int declaredLevels, List<Level> levels, List<Surface> surfaces,
            LoadInventory loads, String executionState, List<String> pending) {}

    @Transactional(readOnly = true)
    public Report inspect(Long projectId, Long revisionId) {
        var revision = structure.get(projectId, revisionId);
        var plan = json.convertValue(revision.architecture(), FloorPlanResponseDto.class);
        var levels = levels(plan);
        var surfaces = orEmpty(plan.getSurfaces()).stream()
                .sorted(Comparator.comparing(HorizontalSurfaceResponseDto::id))
                .map(surface -> new Surface(surface.id(), surface.kind(), surface.elevation(),
                        orEmpty(surface.attachments()).stream()
                                .map(attachment -> new Face(attachment.levelId(), attachment.face()))
                                .distinct().sorted(Comparator.comparing(Face::levelId)
                                        .thenComparing(Face::face))
                                .toList()))
                .toList();
        var inventory = loads.latest(revision).map(entry -> new LoadInventory(entry.id(),
                entry.revisionNumber(), entry.snapshotHash(), entry.input().loads().size(),
                entry.summary().cases().size(),
                entry.summary().cases().stream().filter(c -> c.components().isEmpty())
                        .map(StructuralLoadService.Resultant::id).toList(),
                entry.summary().combinations().size())).orElse(null);

        List<String> pending = new ArrayList<>();
        if (revision.stale()) pending.add("Guarda una nueva captura estructural para revisar el plano vigente.");
        if (levels.size() != revision.input().declaredLevels()) {
            pending.add("Revisa los niveles declarados: no coinciden con las plantas capturadas.");
        }
        levels.stream().filter(level -> level.roomCount() == 0).forEach(level ->
                pending.add("La planta #" + level.id() + " está capturada sin habitaciones."));
        if (surfaces.isEmpty()) pending.add("El plano capturado no contiene superficies horizontales físicas.");
        if (inventory == null) {
            pending.add("Registra las cargas para esta versión estructural.");
        } else {
            if (inventory.caseCount() == 0) pending.add("Captura los casos de carga y sus fuentes.");
            inventory.emptyCaseIds().forEach(id -> pending.add("Revisa el caso " + id + ": no tiene cargas declaradas."));
            if (inventory.combinationCount() == 0) pending.add("Captura las combinaciones y documenta sus factores.");
        }
        pending.add("Falta especificar el modelo analítico con posiciones de aplicación, apoyos, conexiones y diafragmas.");
        pending.add("La cobertura de cargas y combinaciones queda pendiente del perfil y método validados en BP-010.");

        return new Report(revision.revisionNumber(), revision.snapshotHash(), revision.stale(),
                revision.input().declaredLevels(), levels, surfaces, inventory, "NOT_RUN", List.copyOf(pending));
    }

    private List<Level> levels(FloorPlanResponseDto plan) {
        return orEmpty(plan.getLevels()).stream()
                .sorted(Comparator.comparingInt(ProjectLevelResponseDto::levelIndex))
                .map(level -> {
                    var rooms = orEmpty(plan.getRooms()).stream().filter(room -> level.id().equals(room.getLevelId())).toList();
                    var wallIds = rooms.stream().flatMap(room -> orEmpty(room.getWalls()).stream())
                            .map(PhysicalWallGeometryDto::id).distinct().sorted().toList();
                    return new Level(level.id(), level.levelIndex(), level.elevation(), rooms.size(), wallIds);
                })
                .toList();
    }

    private static <T> List<T> orEmpty(List<T> items) {
        return items == null ? List.of() : items;
    }
}
