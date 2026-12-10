package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProjectLevelService {
    private final ProjectRepository projects;
    private final ProjectLevelRepository levels;
    private final RoomRepository rooms;
    private final PhysicalWallService physicalWalls;
    private final HorizontalSurfaceService horizontalSurfaces;
    private final StructuralChangeTracker structuralChanges;
    private final com.acdiorr.buildpilot.sidewalk.SidewalkFootprints sidewalks;
    private final com.acdiorr.buildpilot.stair.StairObstacles stairs;

    public Project lockProject(Long projectId) {
        return projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
    }

    /** Caller holds the project row lock; also supports legacy room API clients. */
    public ProjectLevel resolve(Project project, Long levelId) {
        if (levelId != null) return levels.findByIdAndProjectId(levelId, project.getId())
                .orElseThrow(() -> new ProjectLevelNotFoundException(levelId));
        var existing = levels.findByProjectIdOrderByLevelIndexAsc(project.getId());
        return existing.isEmpty() ? initialize(project) : existing.get(0);
    }

    public ProjectLevel initialize(Project project) {
        return levels.save(ProjectLevel.builder().project(project).levelIndex(0).name("Planta baja")
                .elevation(BigDecimal.ZERO).referenceElevation(true).build());
    }

    @Transactional(readOnly = true)
    public List<ProjectLevelResponseDto> list(Long projectId) {
        if (!projects.existsById(projectId)) throw new ProjectNotFoundException(projectId);
        return levels.findByProjectIdOrderByLevelIndexAsc(projectId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public ProjectLevelResponseDto get(Long projectId, Long levelId) {
        if (!projects.existsById(projectId)) throw new ProjectNotFoundException(projectId);
        return toDto(resolveExisting(projectId, levelId));
    }

    @Transactional
    public ProjectLevelResponseDto create(Long projectId, ProjectLevelRequestDto request) {
        Project project = lockProject(projectId);
        structuralChanges.changed(project);
        var existing = levels.findByProjectIdOrderByLevelIndexAsc(projectId);
        if (existing.size() >= 2) throw new ProjectLevelConflictException("A project supports at most two levels");
        int index = existing.stream().anyMatch(level -> level.getLevelIndex() == 0) ? 1 : 0;
        ProjectLevel level = ProjectLevel.builder().project(project).levelIndex(index).build();
        apply(level, request);
        validateOrder(existing, level);
        horizontalSurfaces.validateProject(projectId);
        return toDto(levels.save(level));
    }

    @Transactional
    public ProjectLevelResponseDto update(Long projectId, Long levelId, ProjectLevelRequestDto request) {
        structuralChanges.changed(lockProject(projectId));
        ProjectLevel level = resolveExisting(projectId, levelId);
        apply(level, request);
        validateOrder(levels.findByProjectIdOrderByLevelIndexAsc(projectId), level);
        stairs.requireLevel(projectId,level);
        horizontalSurfaces.validateProject(projectId);
        return toDto(levels.save(level));
    }

    @Transactional
    public void delete(Long projectId, Long levelId, boolean deleteRooms) {
        structuralChanges.changed(lockProject(projectId));
        ProjectLevel level = resolveExisting(projectId, levelId);
        if (levels.findByProjectIdOrderByLevelIndexAsc(projectId).size() <= 1)
            throw new ProjectLevelConflictException("Keep at least one level in the project");
        if (sidewalks.list(projectId).stream().anyMatch(s -> s.level()==levelId))
            throw new ProjectLevelConflictException("Reasigna o retira las banquetas vinculadas antes de eliminar la planta.");
        if (stairs.usesLevel(projectId,levelId))
            throw new ProjectLevelConflictException("Reasigna o retira las escaleras vinculadas antes de eliminar la planta.");
        var contained = rooms.findByProjectIdAndLevelId(projectId, levelId);
        if (!contained.isEmpty() && !deleteRooms)
            throw new ProjectLevelConflictException("Level contains " + contained.size() +
                    " rooms. Move them first or explicitly confirm deletion with deleteRooms=true");
        // Entity removal preserves existing cascades for elements, openings and material lines.
        horizontalSurfaces.prepareRoomDeletion(projectId,contained.stream().map(Room::getId).collect(java.util.stream.Collectors.toSet()));
        physicalWalls.prepareRoomDeletion(contained.stream().map(Room::getId).collect(java.util.stream.Collectors.toSet()));
        rooms.deleteAll(contained);
        rooms.flush();
        levels.delete(level);
        physicalWalls.refreshProjectQuote(projectId);
    }

    public ProjectLevel resolveExisting(Long projectId, Long levelId) {
        return levels.findByIdAndProjectId(levelId, projectId)
                .orElseThrow(() -> new ProjectLevelNotFoundException(levelId));
    }

    private void apply(ProjectLevel level, ProjectLevelRequestDto request) {
        level.setName(request.name().trim());
        // A reference zero remains labelled as a convention when merely renaming the level.
        if (level.getElevation() == null || request.elevation() == null ||
                level.getElevation().compareTo(request.elevation()) != 0) level.setReferenceElevation(false);
        level.setElevation(request.elevation());
        level.setHeight(request.height());
    }

    private void validateOrder(List<ProjectLevel> existing, ProjectLevel changed) {
        for (ProjectLevel other : existing) {
            if (other.getId().equals(changed.getId()) || other.getElevation() == null || changed.getElevation() == null) continue;
            int comparison = changed.getElevation().compareTo(other.getElevation());
            if ((changed.getLevelIndex() > other.getLevelIndex() && comparison <= 0) ||
                    (changed.getLevelIndex() < other.getLevelIndex() && comparison >= 0))
                throw new ProjectLevelConflictException("Upper level elevation must be higher than the lower level");
        }
    }

    private ProjectLevelResponseDto toDto(ProjectLevel level) {
        return ProjectLevelResponseDto.from(level, rooms.countByLevelId(level.getId()));
    }
}
