package com.acdiorr.buildpilot.service.impl;

import com.acdiorr.buildpilot.dto.RoomRequestDto;
import com.acdiorr.buildpilot.dto.RoomResponseDto;
import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.entity.Room;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.exception.RoomNotFoundException;
import com.acdiorr.buildpilot.mapper.RoomMapper;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.repository.RoomRepository;
import com.acdiorr.buildpilot.service.RoomService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoomServiceImpl implements RoomService {

    private final RoomRepository roomRepository;
    private final ProjectRepository projectRepository;
    private final RoomMapper roomMapper;
    private final com.acdiorr.buildpilot.service.ProjectLevelService levels;
    private final com.acdiorr.buildpilot.service.RoomEstimationService estimation;
    private final com.acdiorr.buildpilot.service.PhysicalWallService physicalWalls;
    private final com.acdiorr.buildpilot.service.HorizontalSurfaceService horizontalSurfaces;
    private final com.acdiorr.buildpilot.service.PlanValidationService planValidation;
    private final com.acdiorr.buildpilot.service.StructuralChangeTracker structuralChanges;

    private final com.acdiorr.buildpilot.trim.TrimSupportGuard trimSupports;

    @Override
    @Transactional
    public RoomResponseDto createRoom(Long projectId, RoomRequestDto request) {
        log.info("Creating room in project id: {}", projectId);
        Project project = levels.lockProject(projectId);
        structuralChanges.changed(project);

        Room room = roomMapper.toEntity(request, project);
        room.setLevel(levels.resolve(project, request.getLevelId()));
        validateModel(room);
        planValidation.requireRoom(room);
        if (room.getGeometryMode() == com.acdiorr.buildpilot.entity.enums.GeometryMode.PHYSICAL_WALLS) {
            room.setDoorCount(0); room.setWindowCount(0);
        }
        return roomMapper.toResponseDto(roomRepository.save(room));
    }

    @Override
    @Transactional(readOnly = true)
    public List<RoomResponseDto> findAllByProject(Long projectId) {
        log.info("Fetching rooms for project id: {}", projectId);
        if (!projectRepository.existsById(projectId)) {
            throw new ProjectNotFoundException(projectId);
        }
        return roomRepository.findByProjectId(projectId)
                .stream()
                .map(roomMapper::toResponseDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RoomResponseDto findById(Long id) {
        log.info("Fetching room id: {}", id);
        return roomRepository.findById(id)
                .map(roomMapper::toResponseDto)
                .orElseThrow(() -> new RoomNotFoundException(id));
    }

    @Override
    @Transactional
    public RoomResponseDto updateRoom(Long id, RoomRequestDto request) {
        log.info("Updating room id: {}", id);
        Long projectId = roomRepository.findProjectIdById(id).orElseThrow(() -> new RoomNotFoundException(id));
        structuralChanges.changed(levels.lockProject(projectId));
        Room existing = roomRepository.findLockedById(id).orElseThrow(() -> new RoomNotFoundException(id));
        com.acdiorr.buildpilot.access.EditRevision.check(request.getExpectedRevision(), existing.getEditRevision());
        existing.setEditRevision(existing.getEditRevision() + 1);
        if (request.getGeometryMode() != null && request.getGeometryMode() != existing.getGeometryMode())
            throw new com.acdiorr.buildpilot.exception.PhysicalWallConflictException("Usa la adopción explícita del modelo físico; no se convierte la estimación existente mediante CRUD");
        if (request.getLevelId() != null && !request.getLevelId().equals(existing.getLevel().getId())) trimSupports.room(id);
        if (request.getLevelId() != null) existing.setLevel(levels.resolve(existing.getProject(), request.getLevelId()));
        boolean geometryChanged = different(existing.getWidth(), request.getWidth())
                || different(existing.getLength(), request.getLength())
                || different(existing.getHeight(), request.getHeight())
                || (request.getShapeType() != null && request.getShapeType() != existing.getShapeType())
                || (request.getWallCount() != null && !request.getWallCount().equals(existing.getWallCount()))
                || (request.getDoorCount() != null && !request.getDoorCount().equals(existing.getDoorCount()))
                || (request.getWindowCount() != null && !request.getWindowCount().equals(existing.getWindowCount()));
        var oldEdges=existing.getGeometryMode()==com.acdiorr.buildpilot.entity.enums.GeometryMode.PHYSICAL_WALLS
                ? com.acdiorr.buildpilot.service.PlanGeometry.localEdges(existing):java.util.List.<com.acdiorr.buildpilot.service.PlanGeometry.Edge>of();
        boolean contourEdit=(request.getContour()!=null && !request.getContour().isEmpty())
                || (request.getShapeType()!=null && request.getShapeType()!=existing.getShapeType());
        roomMapper.updateEntityFromDto(request, existing);
        if(contourEdit && existing.getGeometryMode()==com.acdiorr.buildpilot.entity.enums.GeometryMode.PHYSICAL_WALLS)
            physicalWalls.remapContour(existing,oldEdges);
        validateModel(existing);
        planValidation.requireRoom(existing);
        if (existing.getGeometryMode() == com.acdiorr.buildpilot.entity.enums.GeometryMode.PHYSICAL_WALLS)
            physicalWalls.synchronize(existing, false);
        else if (geometryChanged) estimation.synchronize(existing, false);
        horizontalSurfaces.validateProject(projectId);
        return roomMapper.toResponseDto(roomRepository.save(existing));
    }

    private void validateModel(Room room) {
        boolean physical = room.getGeometryMode() == com.acdiorr.buildpilot.entity.enums.GeometryMode.PHYSICAL_WALLS;
        var shape = room.getShapeType();
        int minimum = shape == com.acdiorr.buildpilot.entity.enums.RoomShapeType.OPEN_AREA ? 2 : 3;
        if ((physical && shape != com.acdiorr.buildpilot.entity.enums.RoomShapeType.RECTANGLE && shape != com.acdiorr.buildpilot.entity.enums.RoomShapeType.IRREGULAR)
                || (!physical && room.getWallCount() < minimum))
            throw new com.acdiorr.buildpilot.exception.InvalidTemplateApplicationException("Forma/conteo incompatible con el modelo de geometría");
    }

    private boolean different(java.math.BigDecimal first, java.math.BigDecimal second) {
        return first == null ? second != null : second == null || first.compareTo(second) != 0;
    }

    @Override
    @Transactional
    public void deleteRoom(Long id) {
        log.info("Deleting room id: {}", id);
        Long projectId = roomRepository.findProjectIdById(id).orElseThrow(() -> new RoomNotFoundException(id));
        structuralChanges.changed(levels.lockProject(projectId));
        Room existing = roomRepository.findLockedById(id).orElseThrow(() -> new RoomNotFoundException(id));
        horizontalSurfaces.prepareRoomDeletion(projectId,java.util.Set.of(id));
        physicalWalls.prepareRoomDeletion(java.util.Set.of(id));
        roomRepository.delete(existing); roomRepository.flush();
        physicalWalls.refreshProjectQuote(projectId);
    }
}

