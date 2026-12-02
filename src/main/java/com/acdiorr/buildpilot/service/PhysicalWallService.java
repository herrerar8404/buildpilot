package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.mapper.ConstructionElementMapper;
import com.acdiorr.buildpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service @RequiredArgsConstructor
public class PhysicalWallService {
    private final RoomRepository rooms;
    private final ProjectLevelService levels;
    private final PhysicalWallRepository walls;
    private final ConstructionElementRepository elements;
    private final ElementMaterialRepository materials;
    private final ElementMaterialService materialService;
    private final ConstructionElementMapper mapper;
    private final QuotationService quotations;

    private Room lockRoom(Long roomId) {
        Long projectId = rooms.findProjectIdById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
        levels.lockProject(projectId);
        return rooms.findLockedById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
    }

    @Transactional(readOnly = true)
    public List<PhysicalWallResponseDto> list(Long roomId) {
        if (!rooms.existsById(roomId)) throw new RoomNotFoundException(roomId);
        return walls.findByRoomIdOrderById(roomId).stream().map(this::response).toList();
    }

    @Transactional(readOnly = true)
    public PhysicalWallResponseDto get(Long roomId, Long wallId) {
        if (!rooms.existsById(roomId)) throw new RoomNotFoundException(roomId);
        return response(walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId)));
    }

    @Transactional
    public void initialize(Long roomId) {
        Room room = lockRoom(roomId);
        if (room.getGeometryMode() == GeometryMode.PHYSICAL_WALLS) return;
        if (!elements.findByRoomId(roomId).isEmpty() || !room.getOpenings().isEmpty()
                || (room.getDoorCount() != null && room.getDoorCount() > 0)
                || (room.getWindowCount() != null && room.getWindowCount() > 0))
            throw new PhysicalWallConflictException("El espacio conserva elementos o aberturas anteriores. Deben conciliarse explícitamente; no se convierten ni eliminan automáticamente.");
        validateRectangle(room);
        room.setGeometryMode(GeometryMode.PHYSICAL_WALLS);
        room.setWallCount(0); room.setDoorCount(0); room.setWindowCount(0);
    }

    @Transactional
    public PhysicalWallResponseDto create(Long roomId, PhysicalWallRequestDto request) {
        Room room = lockRoom(roomId);
        requirePhysical(room);
        if (request.openings().stream().anyMatch(opening -> opening.id() != null))
            throw new InvalidTemplateApplicationException("Las aberturas nuevas no deben usar IDs existentes");
        PhysicalWall wall = PhysicalWall.builder().room(room).build();
        apply(wall, request);
        var candidates = new ArrayList<>(walls.findByRoomIdOrderById(roomId)); candidates.add(wall);
        validate(room, candidates);
        walls.saveAndFlush(wall);
        synchronize(room, false);
        return response(wall);
    }

    @Transactional
    public PhysicalWallResponseDto update(Long roomId, Long wallId, PhysicalWallRequestDto request) {
        Room room = lockRoom(roomId);
        requirePhysical(room);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        apply(wall, request);
        synchronize(room, false);
        walls.flush();
        return response(wall);
    }

    @Transactional
    public void delete(Long roomId, Long wallId, boolean deleteMaterials) {
        Room room = lockRoom(roomId);
        requirePhysical(room);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        var components = elements.findByPhysicalWallIdOrderById(wallId);
        if (!deleteMaterials && components.stream().anyMatch(e -> materials.existsByConstructionElementId(e.getId())))
            throw new PhysicalWallConflictException("El muro tiene materiales. Confirma deleteMaterials=true para eliminar el muro y sus materiales.");
        elements.deleteAll(components); elements.flush();
        walls.delete(wall); walls.flush();
        synchronize(room, false);
    }

    @Transactional
    public List<PhysicalWallResponseDto> reestimate(Long roomId) {
        Room room = lockRoom(roomId);
        requirePhysical(room);
        synchronize(room, true);
        return walls.findByRoomIdOrderById(roomId).stream().map(this::response).toList();
    }

    /** Caller owns the project/room locks; also invoked by room dimension edits. */
    public void synchronize(Room room, boolean reprice) {
        requirePhysical(room);
        var all = walls.findByRoomIdOrderById(room.getId());
        validate(room, all);
        for (PhysicalWall wall : all) {
            BigDecimal area = netArea(wall);
            var current = elements.findByPhysicalWallIdOrderById(wall.getId());
            for (PhysicalWall.Component component : PhysicalWall.Component.values()) {
                ConstructionElement target = current.stream().filter(e -> e.getWallComponent() == component).findFirst()
                        .orElseGet(() -> ConstructionElement.builder().room(room).physicalWall(wall).wallComponent(component)
                                .elementType(ElementType.WALL).unitMeasure(UnitMeasure.M2).build());
                boolean areaChanged = target.getCalculatedArea() == null || target.getCalculatedArea().compareTo(area) != 0;
                String label = switch (component) { case BODY -> "cuerpo común"; case FACE_A -> "cara A (hacia el espacio)"; case FACE_B -> "cara B (opuesta)"; };
                target.setName(wall.getName() + " — " + label);
                target.setCalculatedArea(area); target.setQuantity(area);
                elements.save(target);
                if (areaChanged || reprice) {
                    for (ElementMaterial material : materials.findByConstructionElementId(target.getId())) {
                        materialService.updateElementMaterial(material.getId(), ElementMaterialRequestDto.builder()
                                .requiredQuantity(area.multiply(material.getPerformancePerM2()).setScale(4, RoundingMode.HALF_UP))
                                .performancePerM2(material.getPerformancePerM2()).wastePercentage(material.getWastePercentage())
                                .notes(material.getNotes()).build());
                    }
                }
            }
        }
        room.setWallCount(all.size());
        room.setDoorCount((int) all.stream().flatMap(w -> w.getOpenings().stream()).filter(o -> o.getType() == RoomOpening.OpeningType.DOOR).count());
        room.setWindowCount((int) all.stream().flatMap(w -> w.getOpenings().stream()).filter(o -> o.getType() == RoomOpening.OpeningType.WINDOW).count());
        quotations.recalculateProjectQuotationIfExists(room.getProject().getId());
    }

    private void apply(PhysicalWall wall, PhysicalWallRequestDto request) {
        wall.setName(request.name().trim()); wall.setSideNumber(request.sideNumber()); wall.setOffset(request.offset());
        wall.setLength(request.length()); wall.setHeight(request.height()); wall.setThickness(request.thickness());
        wall.setStructuralRole(request.structuralRole());
        Map<Long, WallOpening> existing = new HashMap<>();
        for (WallOpening opening : wall.getOpenings()) existing.put(opening.getId(), opening);
        Set<Long> seen = new HashSet<>();
        List<WallOpening> replacement = new ArrayList<>();
        for (var input : request.openings()) {
            WallOpening opening;
            if (input.id() == null) opening = WallOpening.builder().wall(wall).build();
            else {
                if (!seen.add(input.id())) throw new InvalidTemplateApplicationException("ID de abertura repetido");
                opening = existing.get(input.id());
                if (opening == null) throw new PhysicalWallNotFoundException(input.id());
            }
            opening.setType(input.type()); opening.setX(input.x()); opening.setY(input.y());
            opening.setWidth(input.width()); opening.setHeight(input.height()); replacement.add(opening);
        }
        wall.getOpenings().clear(); wall.getOpenings().addAll(replacement);
    }

    public static BigDecimal netArea(PhysicalWall wall) {
        BigDecimal openings = wall.getOpenings().stream().map(o -> o.getWidth().multiply(o.getHeight()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return wall.getLength().multiply(wall.getHeight()).subtract(openings).setScale(4, RoundingMode.HALF_UP);
    }

    private void requirePhysical(Room room) {
        if (room.getGeometryMode() != GeometryMode.PHYSICAL_WALLS)
            throw new PhysicalWallConflictException("El espacio usa el modelo anterior; su adopción debe ser explícita y sin datos ambiguos");
        validateRectangle(room);
    }

    private void validateRectangle(Room room) {
        if (room.getShapeType() != RoomShapeType.RECTANGLE)
            throw new InvalidTemplateApplicationException("Los muros físicos requieren contorno rectangular en BP-005");
        positive(room.getWidth()); positive(room.getLength()); positive(room.getHeight());
    }

    private void validate(Room room, List<PhysicalWall> candidates) {
        validateRectangle(room);
        for (int i = 0; i < candidates.size(); i++) {
            PhysicalWall wall = candidates.get(i);
            if (wall.getSideNumber() == null || wall.getSideNumber() < 1 || wall.getSideNumber() > 4)
                throw new InvalidTemplateApplicationException("Lado de contorno inválido");
            positive(wall.getLength()); positive(wall.getHeight()); positive(wall.getThickness()); nonnegative(wall.getOffset());
            BigDecimal span = wall.getSideNumber() % 2 == 1 ? room.getWidth() : room.getLength();
            if (wall.getOffset().add(wall.getLength()).compareTo(span) > 0 || wall.getHeight().compareTo(room.getHeight()) > 0)
                throw new InvalidTemplateApplicationException("El tramo no cabe en el lado o altura del espacio");
            for (int j = 0; j < i; j++) {
                PhysicalWall other = candidates.get(j);
                if (other.getSideNumber().equals(wall.getSideNumber()) && overlaps(wall.getOffset(), wall.getLength(), other.getOffset(), other.getLength()))
                    throw new InvalidTemplateApplicationException("Los tramos de un mismo lado no pueden solaparse");
            }
            var openings = wall.getOpenings();
            for (int j = 0; j < openings.size(); j++) {
                WallOpening opening = openings.get(j);
                nonnegative(opening.getX()); nonnegative(opening.getY()); positive(opening.getWidth()); positive(opening.getHeight());
                if (opening.getX().add(opening.getWidth()).compareTo(wall.getLength()) > 0 ||
                        opening.getY().add(opening.getHeight()).compareTo(wall.getHeight()) > 0)
                    throw new InvalidTemplateApplicationException("La abertura no cabe dentro del muro");
                for (int k = 0; k < j; k++) {
                    WallOpening other = openings.get(k);
                    if (overlaps(opening.getX(), opening.getWidth(), other.getX(), other.getWidth()) &&
                            overlaps(opening.getY(), opening.getHeight(), other.getY(), other.getHeight()))
                        throw new InvalidTemplateApplicationException("Las aberturas del muro no pueden solaparse");
                }
            }
            BigDecimal area = netArea(wall);
            positive(area);
            if (area.precision() - area.scale() > 10)
                throw new InvalidTemplateApplicationException("El área del muro excede la precisión admitida");
        }
    }

    private boolean overlaps(BigDecimal start, BigDecimal size, BigDecimal other, BigDecimal otherSize) {
        return start.compareTo(other.add(otherSize)) < 0 && other.compareTo(start.add(size)) < 0;
    }
    private void positive(BigDecimal value) {
        if (value == null || value.signum() <= 0) throw new InvalidTemplateApplicationException("Las medidas y áreas netas deben ser positivas");
    }
    private void nonnegative(BigDecimal value) {
        if (value == null || value.signum() < 0) throw new InvalidTemplateApplicationException("Las posiciones deben ser no negativas");
    }
    private PhysicalWallResponseDto response(PhysicalWall wall) {
        BigDecimal area = netArea(wall);
        return new PhysicalWallResponseDto(PhysicalWallGeometryDto.from(wall), area,
                area.multiply(wall.getThickness()).setScale(6, RoundingMode.HALF_UP),
                elements.findByPhysicalWallIdOrderById(wall.getId()).stream().map(mapper::toResponseDto).toList());
    }
}
