package com.acdiorr.buildpilot.service.impl;

import com.acdiorr.buildpilot.dto.ProjectRequestDto;
import com.acdiorr.buildpilot.dto.ProjectResponseDto;
import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.mapper.ProjectMapper;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.service.ProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectServiceImpl implements ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMapper projectMapper;
    private final com.acdiorr.buildpilot.service.ProjectLevelService levels;
    private final com.acdiorr.buildpilot.service.PhysicalWallService physicalWalls;
    private final com.acdiorr.buildpilot.service.HorizontalSurfaceService horizontalSurfaces;
    private final com.acdiorr.buildpilot.repository.RoomRepository rooms;
    private final com.acdiorr.buildpilot.service.PlanValidationService planValidation;
    private final com.acdiorr.buildpilot.service.StructuralChangeTracker structuralChanges;
    private final com.acdiorr.buildpilot.sidewalk.SidewalkFootprints sidewalks;
    private final com.acdiorr.buildpilot.stair.StairObstacles stairs;

    @Override
    @Transactional
    public ProjectResponseDto createProject(ProjectRequestDto request) {
        Project project = projectMapper.toEntity(request);
        if (project.getCreationDate() == null) {
            project.setCreationDate(LocalDate.now());
        }
        log.info("Creating new project: {}", project.getProjectName());
        Project saved = projectRepository.save(project);
        levels.initialize(saved);
        return projectMapper.toResponseDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectResponseDto> findAll() {
        log.info("Fetching all projects");
        return projectRepository.findAll()
                .stream()
                .map(projectMapper::toResponseDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectResponseDto findById(Long id) {
        log.info("Fetching project with id: {}", id);
        return projectRepository.findById(id)
                .map(projectMapper::toResponseDto)
                .orElseThrow(() -> new ProjectNotFoundException(id));
    }

    @Override
    @Transactional
    public ProjectResponseDto updateProject(Long id, ProjectRequestDto request) {
        log.info("Updating project with id: {}", id);
        Project existing = levels.lockProject(id);
        com.acdiorr.buildpilot.access.EditRevision.check(request.getExpectedRevision(), existing.getEditRevision());
        existing.setEditRevision(existing.getEditRevision() + 1);
        boolean landChanged=!java.util.Objects.equals(existing.getLandWidth(),request.getLandWidth())
                || !java.util.Objects.equals(existing.getLandLength(),request.getLandLength());
        boolean addressChanged=!java.util.Objects.equals(existing.getAddress(),request.getAddress());
        projectMapper.updateEntityFromDto(request, existing);
        if(addressChanged) structuralChanges.changed(existing);
        if(landChanged) {planValidation.requireLand(existing);structuralChanges.changed(existing);}
        return projectMapper.toResponseDto(projectRepository.save(existing));
    }

    @Override
    @Transactional
    public void deleteProject(Long id) {
        log.info("Deleting project with id: {}", id);
        Project project = levels.lockProject(id);
        if (!stairs.list(id).isEmpty())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                "Retira las escaleras del proyecto antes de eliminarlo.");
        if (!sidewalks.list(id).isEmpty())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                "Retira las banquetas del proyecto antes de eliminarlo.");
        if(projectRepository.hasCommercialVersions(id)) throw new com.acdiorr.buildpilot.exception.QuotationValidationException("El proyecto conserva versiones comerciales inmutables; no puede eliminarse con su historial.");
        horizontalSurfaces.prepareRoomDeletion(id,rooms.findByProjectId(id).stream().map(com.acdiorr.buildpilot.entity.Room::getId).collect(java.util.stream.Collectors.toSet()));
        physicalWalls.prepareRoomDeletion(rooms.findByProjectId(id).stream().map(com.acdiorr.buildpilot.entity.Room::getId)
                .collect(java.util.stream.Collectors.toSet()));
        projectRepository.delete(project);
    }
}
