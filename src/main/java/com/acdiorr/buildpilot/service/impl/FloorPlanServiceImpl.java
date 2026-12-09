package com.acdiorr.buildpilot.service.impl;

import com.acdiorr.buildpilot.dto.FloorPlanResponseDto;
import com.acdiorr.buildpilot.dto.FloorPlanRoomDto;
import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.entity.Room;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.repository.RoomRepository;
import com.acdiorr.buildpilot.service.FloorPlanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class FloorPlanServiceImpl implements FloorPlanService {

    private final ProjectRepository projectRepository;
    private final RoomRepository roomRepository;
    private final com.acdiorr.buildpilot.repository.ProjectLevelRepository levelRepository;
    private final com.acdiorr.buildpilot.repository.PhysicalWallRepository wallRepository;
    private final com.acdiorr.buildpilot.service.HorizontalSurfaceService horizontalSurfaces;
    private final com.acdiorr.buildpilot.service.PlanValidationService planValidation;

    @Override
    @Transactional(readOnly = true)
    public FloorPlanResponseDto getFloorPlan(Long projectId) {
        return getFloorPlan(projectId, null);
    }

    @Override
    @Transactional(readOnly = true)
    public FloorPlanResponseDto getFloorPlan(Long projectId, Long levelId) {
        log.info("Fetching floor plan for project id: {}", projectId);

        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        var levels = levelRepository.findByProjectIdOrderByLevelIndexAsc(projectId);
        if (levelId != null && levels.stream().noneMatch(level -> levelId.equals(level.getId())))
            throw new com.acdiorr.buildpilot.exception.ProjectLevelNotFoundException(levelId);
        var allRooms = roomRepository.findByProjectId(projectId);
        List<FloorPlanRoomDto> roomDtos = allRooms
                .stream()
                .filter(room -> levelId == null || levelId.equals(room.getLevel().getId()))
                .sorted(Comparator.comparing(Room::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(this::toFloorPlanRoomDto)
                .toList();

        return FloorPlanResponseDto.builder()
                .validation(planValidation.inspect(projectId)).buildableContour(java.util.List.copyOf(project.getBuildableContour()))
                .projectId(project.getId())
                .projectName(project.getProjectName())
                .landWidth(project.getLandWidth())
                .landLength(project.getLandLength())
                .rooms(roomDtos)
                .selectedLevelId(levelId)
                .surfaces(horizontalSurfaces.list(projectId))
                .levels(levels.stream().map(level -> com.acdiorr.buildpilot.dto.ProjectLevelResponseDto.from(level,
                        allRooms.stream().filter(room -> level.getId().equals(room.getLevel().getId())).count())).toList())
                .build();
    }

    private FloorPlanRoomDto toFloorPlanRoomDto(Room room) {
        return FloorPlanRoomDto.builder()
                .id(room.getId())
                .editRevision(room.getEditRevision())
                .enclosure(room.getEnclosure()).contour(java.util.List.copyOf(room.getContour()))
                .area(com.acdiorr.buildpilot.service.PlanGeometry.area(room)).perimeter(com.acdiorr.buildpilot.service.PlanGeometry.perimeter(room))
                .sides(com.acdiorr.buildpilot.service.PlanGeometry.area(room)==null?java.util.List.of():com.acdiorr.buildpilot.service.PlanGeometry.localEdges(room))
                .geometryMode(room.getGeometryMode())
                .walls(wallRepository.findByRoomIdOrderById(room.getId()).stream().map(wall -> com.acdiorr.buildpilot.dto.PhysicalWallGeometryDto.from(wall, room.getId())).toList())
                .levelId(room.getLevel().getId())
                .levelName(room.getLevel().getName())
                .name(room.getName())
                .roomType(room.getRoomType())
                .shapeType(room.getShapeType())
                .wallCount(room.getWallCount())
                .width(room.getWidth())
                .height(room.getHeight())
                .openings(List.copyOf(room.getOpenings()))
                .length(room.getLength())
                .positionX(room.getPositionX())
                .positionY(room.getPositionY())
                .build();
    }
}
