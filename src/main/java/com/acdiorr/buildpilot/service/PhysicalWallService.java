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
    private final ProjectMutationLock mutationLock;
    private final WallOpeningRepository openingRepository;
    private final PhysicalWallRepository walls;
    private final ConstructionElementRepository elements;
    private final ElementMaterialRepository materials;
    private final ElementMaterialService materialService;
    private final ConstructionElementMapper mapper;
    private final QuotationService quotations;

    private Room lockRoom(Long roomId) {
        mutationLock.lockProjectForRoom(roomId);
        return rooms.findLockedById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
    }

    @Transactional(readOnly = true)
    public List<PhysicalWallResponseDto> list(Long roomId) {
        if (!rooms.existsById(roomId)) throw new RoomNotFoundException(roomId);
        return walls.findByRoomIdOrderById(roomId).stream().map(w -> response(w, roomId)).toList();
    }

    @Transactional(readOnly = true)
    public PhysicalWallResponseDto get(Long roomId, Long wallId) {
        if (!rooms.existsById(roomId)) throw new RoomNotFoundException(roomId);
        return response(walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId)), roomId);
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
        return response(wall, roomId);
    }

    @Transactional
    public PhysicalWallResponseDto update(Long roomId, Long wallId, PhysicalWallRequestDto request) {
        Room room = lockRoom(roomId);
        requirePhysical(room);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        if (!wall.getRoom().getId().equals(roomId)) {
            int canonicalSide = opposite(request.sideNumber());
            BigDecimal canonicalOffset = alongBase(room, canonicalSide).add(request.offset())
                    .subtract(alongBase(wall.getRoom(), canonicalSide));
            request = new PhysicalWallRequestDto(request.name(), canonicalSide, canonicalOffset, request.length(),
                    request.height(), request.thickness(), request.structuralRole(), request.openings());
        }
        apply(wall, request);
        if (wall.getSharedRoom() != null) {
            wall.setSharedSideNumber(opposite(wall.getSideNumber()));
            wall.setSharedOffset(alongBase(wall.getRoom(), wall.getSideNumber()).add(wall.getOffset())
                    .subtract(alongBase(wall.getSharedRoom(), wall.getSideNumber())));
        }
        synchronize(room, false);
        walls.flush();
        return response(wall, roomId);
    }

    @Transactional
    public void delete(Long roomId, Long wallId, boolean deleteMaterials) {
        Room room = lockRoom(roomId);
        requirePhysical(room);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        if (wall.getSharedRoom() != null)
            throw new PhysicalWallConflictException("Desvincula primero el muro compartido; eliminarlo afectaría a otra habitación.");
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
        return walls.findByRoomIdOrderById(roomId).stream().map(w -> response(w, roomId)).toList();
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
                Room assigned = component == PhysicalWall.Component.FACE_B && wall.getSharedRoom() != null
                        ? wall.getSharedRoom() : wall.getRoom();
                target.setRoom(assigned);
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
        Set<Room> affected = new HashSet<>(); affected.add(room);
        for (PhysicalWall wall : all) {
            affected.add(wall.getRoom());
            if (wall.getSharedRoom() != null) affected.add(wall.getSharedRoom());
        }
        for (Room linked : affected) {
            var connected = walls.findByRoomIdOrderById(linked.getId());
            validate(linked, connected);
            deriveCounts(linked, connected);
        }
        quotations.recalculateProjectQuotationIfExists(room.getProject().getId());
    }

    private void deriveCounts(Room room, List<PhysicalWall> all) {
        room.setWallCount(all.size());
        room.setDoorCount((int) all.stream().flatMap(w -> w.getOpenings().stream()).filter(o -> o.getType() == RoomOpening.OpeningType.DOOR).count());
        room.setWindowCount((int) all.stream().flatMap(w -> w.getOpenings().stream()).filter(o -> o.getType() == RoomOpening.OpeningType.WINDOW).count());
    }

    /** Manual, transactional linking. The source body is authoritative; conflicting recipes are never summed. */
    @Transactional
    public PhysicalWallResponseDto share(Long roomId, Long wallId, ShareWallRequestDto request) {
        Room owner = lockRoom(roomId);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        if (!wall.getRoom().getId().equals(roomId))
            throw new PhysicalWallConflictException("La vinculación se administra desde la habitación responsable del cuerpo común.");
        if (wall.getSharedRoom() != null) {
            if (wall.getSharedRoom().getId().equals(request.targetRoomId()) && wall.getLength().compareTo(request.length()) == 0
                    && wall.getSharedSideNumber().equals(request.targetSideNumber()) && wall.getSharedOffset().compareTo(request.targetOffset()) == 0)
                return response(wall, roomId);
            throw new PhysicalWallConflictException("El muro ya está compartido. Desvincúlalo antes de cambiar la habitación relacionada.");
        }
        Room target = rooms.findById(request.targetRoomId()).orElseThrow(() -> new RoomNotFoundException(request.targetRoomId()));
        if (owner.getId().equals(target.getId()) || !owner.getProject().getId().equals(target.getProject().getId()))
            throw new PhysicalWallConflictException("Elige otra habitación del mismo proyecto.");
        requirePhysical(owner); requirePhysical(target);
        // Validate coincidence before splitting anything; all subsequent failures roll back the complete operation.
        PhysicalWall candidate = PhysicalWall.builder().room(owner).name(wall.getName()).sideNumber(wall.getSideNumber())
                .offset(wall.getOffset().add(request.from())).length(request.length()).height(wall.getHeight()).thickness(wall.getThickness())
                .structuralRole(wall.getStructuralRole()).sharedRoom(target).sharedSideNumber(request.targetSideNumber()).sharedOffset(request.targetOffset()).build();
        validateShared(candidate);
        if (request.from().signum() < 0 || request.length().signum() <= 0 || request.from().add(request.length()).compareTo(wall.getLength()) > 0)
            throw new PhysicalWallConflictException("El tramo compartido debe estar dentro del muro de origen.");
        var intersections = walls.findByRoomIdOrderById(target.getId()).stream()
                .filter(w -> sideIn(w, target) == request.targetSideNumber()
                        && overlaps(offsetIn(w, target), w.getLength(), request.targetOffset(), request.length())).toList();
        if (intersections.size() > 1) throw new PhysicalWallConflictException("El tramo destino cruza varios muros; concilia o divide esos tramos antes de vincular.");
        PhysicalWall receiver = intersections.isEmpty() ? null : intersections.get(0);
        if (receiver != null) {
            if (receiver.getSharedRoom() != null || offsetIn(receiver, target).compareTo(request.targetOffset()) > 0
                    || offsetIn(receiver, target).add(receiver.getLength()).compareTo(request.targetOffset().add(request.length())) < 0)
                throw new PhysicalWallConflictException("El muro destino debe contener todo el tramo y no estar compartido con otra habitación.");
            if (receiver.getHeight().compareTo(wall.getHeight()) != 0 || receiver.getThickness().compareTo(wall.getThickness()) != 0
                    || receiver.getStructuralRole() != wall.getStructuralRole())
                throw new PhysicalWallConflictException("Altura, espesor y función de ambos muros deben coincidir; concilia las diferencias explícitamente.");
            if (hasMaterials(component(receiver, PhysicalWall.Component.BODY)) || hasMaterials(component(receiver, PhysicalWall.Component.FACE_B)))
                throw new PhysicalWallConflictException("El destino tiene materiales comunes o de su cara opuesta. Concilia esas recetas antes de conservar un único cuerpo.");
        }
        split(wall, request.from(), request.length());
        if (receiver != null) {
            split(receiver, request.targetOffset().subtract(receiver.getOffset()), request.length());
            ConstructionElement face = component(receiver, PhysicalWall.Component.FACE_A);
            ConstructionElement opposite = component(wall, PhysicalWall.Component.FACE_B);
            if (hasMaterials(face) && hasMaterials(opposite))
                throw new PhysicalWallConflictException("Ambos muros tienen acabados para la misma cara. Concilia uno antes de vincular.");
            if (!receiver.getOpenings().isEmpty() && !wall.getOpenings().isEmpty() && !sameOpenings(wall, receiver))
                throw new PhysicalWallConflictException("Las aberturas no coinciden. Se conserva el origen; concilia el destino antes de vincular.");
            if (wall.getOpenings().isEmpty()) {
                for (WallOpening opening : List.copyOf(receiver.getOpenings())) {
                    opening.setWall(wall); wall.getOpenings().add(opening);
                }
                receiver.getOpenings().clear();
            }
            for (ElementMaterial line : materials.findByConstructionElementId(face.getId())) {
                line.setConstructionElement(opposite); materials.save(line);
            }
            materials.flush(); openingRepository.flush();
            elements.deleteAll(elements.findByPhysicalWallIdOrderById(receiver.getId())); elements.flush();
            walls.delete(receiver); walls.flush();
        }
        wall.setSharedRoom(target); wall.setSharedSideNumber(request.targetSideNumber()); wall.setSharedOffset(request.targetOffset());
        synchronize(owner, false); walls.flush();
        return response(wall, roomId);
    }

    @Transactional
    public void unshare(Long roomId, Long wallId) {
        Room owner = lockRoom(roomId);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        if (!wall.getRoom().getId().equals(roomId)) throw new PhysicalWallConflictException("Desvincula desde la habitación responsable del cuerpo común.");
        Room previous = wall.getSharedRoom();
        if (previous == null) return;
        // Preserve both finish recipes on the still-existing wall; destination no longer owns this surface.
        wall.setSharedRoom(null); wall.setSharedSideNumber(null); wall.setSharedOffset(null);
        synchronize(owner, false);
        deriveCounts(previous, walls.findByRoomIdOrderById(previous.getId()));
    }

    /** Caller holds the project lock. Remove memberships before room/level/project cascades run. */
    public void prepareRoomDeletion(Set<Long> deleting) {
        if (deleting.isEmpty()) return;
        Long projectId = rooms.findProjectIdById(deleting.iterator().next()).orElseThrow();
        Set<Room> survivors = new HashSet<>();
        var projectWalls = walls.findByRoomProjectIdOrderById(projectId);
        for (PhysicalWall wall : projectWalls) {
            Room owner = wall.getRoom(), other = wall.getSharedRoom();
            if (other == null || (!deleting.contains(owner.getId()) && !deleting.contains(other.getId()))) continue;
            if (deleting.contains(owner.getId()) && !deleting.contains(other.getId())) {
                elements.delete(component(wall, PhysicalWall.Component.FACE_A)); elements.flush();
                ConstructionElement survivingFace = component(wall, PhysicalWall.Component.FACE_B);
                survivingFace.setWallComponent(PhysicalWall.Component.FACE_A); survivingFace.setRoom(other);
                component(wall, PhysicalWall.Component.BODY).setRoom(other);
                wall.setRoom(other); wall.setSideNumber(wall.getSharedSideNumber()); wall.setOffset(wall.getSharedOffset());
                survivors.add(other);
            } else if (!deleting.contains(owner.getId())) {
                elements.delete(component(wall, PhysicalWall.Component.FACE_B)); elements.flush();
                survivors.add(owner);
            } else {
                component(wall, PhysicalWall.Component.FACE_B).setRoom(owner);
            }
            wall.setSharedRoom(null); wall.setSharedSideNumber(null); wall.setSharedOffset(null);
        }
        elements.flush(); walls.flush();
        // Explicit entity removal keeps Hibernate's managed graph consistent with the room FK cascade.
        var removedWalls = projectWalls.stream().filter(w -> deleting.contains(w.getRoom().getId())).toList();
        for (PhysicalWall removed : removedWalls) elements.deleteAll(elements.findByPhysicalWallIdOrderById(removed.getId()));
        elements.flush(); walls.deleteAll(removedWalls); walls.flush();
        for (Room survivor : survivors) synchronize(survivor, false);
    }

    public void refreshProjectQuote(Long projectId) { quotations.recalculateProjectQuotationIfExists(projectId); }

    private ConstructionElement component(PhysicalWall wall, PhysicalWall.Component type) {
        return elements.findByPhysicalWallIdOrderById(wall.getId()).stream().filter(e -> e.getWallComponent() == type).findFirst().orElseThrow();
    }
    private boolean hasMaterials(ConstructionElement element) { return materials.existsByConstructionElementId(element.getId()); }
    private int opposite(int side) { return side <= 2 ? side + 2 : side - 2; }
    private int sideIn(PhysicalWall wall, Room room) { return wall.getRoom().getId().equals(room.getId()) ? wall.getSideNumber() : wall.getSharedSideNumber(); }
    private BigDecimal offsetIn(PhysicalWall wall, Room room) { return wall.getRoom().getId().equals(room.getId()) ? wall.getOffset() : wall.getSharedOffset(); }
    private BigDecimal alongBase(Room room, int side) {
        BigDecimal value = side % 2 == 1 ? room.getPositionX() : room.getPositionY();
        if (value == null) throw new PhysicalWallConflictException("Completa las coordenadas de ambas habitaciones para compartir el muro.");
        return value;
    }
    private BigDecimal edge(Room room, int side) {
        BigDecimal value = side % 2 == 1 ? room.getPositionY() : room.getPositionX();
        if (value == null) throw new PhysicalWallConflictException("Completa las coordenadas de ambas habitaciones para compartir el muro.");
        return value.add(side == 2 ? room.getWidth() : side == 3 ? room.getLength() : BigDecimal.ZERO);
    }
    private void validateShared(PhysicalWall wall) {
        Room target = wall.getSharedRoom();
        if (target == null) return;
        Room owner = wall.getRoom();
        requirePhysical(target);
        if (owner.getId().equals(target.getId()) || !owner.getProject().getId().equals(target.getProject().getId())
                || !owner.getLevel().getId().equals(target.getLevel().getId()))
            throw new PhysicalWallConflictException("Un muro solo puede compartir dos habitaciones distintas del mismo proyecto y planta.");
        if (wall.getSharedSideNumber() != opposite(wall.getSideNumber())
                || edge(owner, wall.getSideNumber()).compareTo(edge(target, wall.getSharedSideNumber())) != 0
                || alongBase(owner, wall.getSideNumber()).add(wall.getOffset()).compareTo(alongBase(target, wall.getSharedSideNumber()).add(wall.getSharedOffset())) != 0)
            throw new PhysicalWallConflictException("Los tramos deben coincidir en coordenadas y tener lados opuestos. Corrige la ubicación antes de guardar.");
        BigDecimal span = wall.getSharedSideNumber() % 2 == 1 ? target.getWidth() : target.getLength();
        if (wall.getSharedOffset().signum() < 0 || wall.getSharedOffset().add(wall.getLength()).compareTo(span) > 0
                || wall.getHeight().compareTo(target.getHeight()) > 0)
            throw new PhysicalWallConflictException("El muro compartido no cabe en la habitación destino; divide o concilia las diferencias de altura/longitud.");
    }
    private boolean sameOpenings(PhysicalWall a, PhysicalWall b) {
        java.util.function.Function<WallOpening,String> key = o -> o.getType()+":"+o.getX().stripTrailingZeros()+":"+o.getY().stripTrailingZeros()+":"+o.getWidth().stripTrailingZeros()+":"+o.getHeight().stripTrailingZeros();
        return a.getOpenings().stream().map(key).sorted().toList().equals(b.getOpenings().stream().map(key).sorted().toList());
    }

    /** The selected middle segment keeps its IDs; remaining segments retain measured openings and recipes. */
    private void split(PhysicalWall selected, BigDecimal from, BigDecimal length) {
        if (from.signum() == 0 && length.compareTo(selected.getLength()) == 0) return;
        BigDecimal end = from.add(length), oldLength = selected.getLength(), oldOffset = selected.getOffset();
        for (WallOpening opening : selected.getOpenings()) {
            BigDecimal stop = opening.getX().add(opening.getWidth());
            if ((opening.getX().compareTo(from) < 0 && stop.compareTo(from) > 0)
                    || (opening.getX().compareTo(end) < 0 && stop.compareTo(end) > 0))
                throw new PhysicalWallConflictException("Una abertura cruza el corte del tramo; cambia el límite antes de dividir el muro.");
        }
        var originalComponents = elements.findByPhysicalWallIdOrderById(selected.getId());
        Map<PhysicalWall,BigDecimal> starts = new LinkedHashMap<>();
        if (from.signum() > 0) starts.put(copySegment(selected, oldOffset, from), BigDecimal.ZERO);
        if (end.compareTo(oldLength) < 0) starts.put(copySegment(selected, oldOffset.add(end), oldLength.subtract(end)), end);
        starts.put(selected, from);
        var openings = List.copyOf(selected.getOpenings()); selected.getOpenings().clear();
        selected.setOffset(oldOffset.add(from)); selected.setLength(length);
        for (var entry : starts.entrySet()) {
            PhysicalWall segment = entry.getKey(); BigDecimal start = entry.getValue();
            for (WallOpening opening : openings) {
                if (opening.getX().compareTo(start) >= 0 && opening.getX().compareTo(start.add(segment.getLength())) < 0) {
                    // Delay X changes until all segment memberships are determined below.
                    segment.getOpenings().add(opening); opening.setWall(segment);
                }
            }
        }
        for (var entry : starts.entrySet()) for (WallOpening opening : entry.getKey().getOpenings()) opening.setX(opening.getX().subtract(entry.getValue()));
        walls.saveAll(starts.keySet()); walls.flush();
        for (ConstructionElement original : originalComponents) {
            var savedLines = materials.findByConstructionElementId(original.getId());
            Map<Long,BigDecimal> remainingCost = new HashMap<>();
            for (ElementMaterial line : savedLines) remainingCost.put(line.getId(), line.getCalculatedCost());
            // Snapshot values before changing the selected segment's lines.
            Map<Long,BigDecimal> oldFinal = new HashMap<>(), oldCost = new HashMap<>();
            for (ElementMaterial line : savedLines) { oldFinal.put(line.getId(), line.getFinalQuantity()); oldCost.put(line.getId(), line.getCalculatedCost()); }
            for (PhysicalWall segment : starts.keySet()) {
                BigDecimal area = netArea(segment);
                ConstructionElement target = segment == selected ? original : ConstructionElement.builder().room(selected.getRoom()).physicalWall(segment)
                        .wallComponent(original.getWallComponent()).name(original.getName()).elementType(ElementType.WALL).unitMeasure(UnitMeasure.M2)
                        .constructionTemplate(original.getConstructionTemplate()).description(original.getDescription()).build();
                target.setCalculatedArea(area); target.setQuantity(area); elements.save(target);
                for (ElementMaterial saved : savedLines) {
                    ElementMaterial line = segment == selected ? saved : ElementMaterial.builder().constructionElement(target).material(saved.getMaterial())
                            .performancePerM2(saved.getPerformancePerM2()).wastePercentage(saved.getWastePercentage()).notes(saved.getNotes()).build();
                    BigDecimal base = area.multiply(saved.getPerformancePerM2()).setScale(4, RoundingMode.HALF_UP);
                    BigDecimal waste = saved.getWastePercentage() == null ? BigDecimal.ZERO : saved.getWastePercentage();
                    BigDecimal quantity = base.multiply(BigDecimal.ONE.add(waste.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP))).setScale(4, RoundingMode.HALF_UP);
                    if (quantity.signum() <= 0) throw new PhysicalWallConflictException("El corte produce cantidades inferiores a la precisión admitida.");
                    BigDecimal cost = segment == selected ? remainingCost.get(saved.getId())
                            : oldCost.get(saved.getId()).multiply(quantity).divide(oldFinal.get(saved.getId()), 2, RoundingMode.HALF_UP);
                    if (cost.signum() < 0) throw new PhysicalWallConflictException("El corte no permite conservar costos con la precisión monetaria admitida.");
                    remainingCost.put(saved.getId(), remainingCost.get(saved.getId()).subtract(cost));
                    line.setRequiredQuantity(base); line.setFinalQuantity(quantity); line.setCalculatedCost(cost); materials.save(line);
                }
            }
        }
        elements.flush(); materials.flush();
    }
    private PhysicalWall copySegment(PhysicalWall source, BigDecimal offset, BigDecimal length) {
        return PhysicalWall.builder().room(source.getRoom()).name(source.getName()).sideNumber(source.getSideNumber()).offset(offset)
                .length(length).height(source.getHeight()).thickness(source.getThickness()).structuralRole(source.getStructuralRole()).build();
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
        openingRepository.deleteAll(wall.getOpenings().stream().filter(o -> !replacement.contains(o)).toList());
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
            validateShared(wall);
            int side = sideIn(wall, room);
            BigDecimal offset = offsetIn(wall, room);
            nonnegative(offset);
            if (wall.getSideNumber() == null || wall.getSideNumber() < 1 || wall.getSideNumber() > 4)
                throw new InvalidTemplateApplicationException("Lado de contorno inválido");
            positive(wall.getLength()); positive(wall.getHeight()); positive(wall.getThickness()); nonnegative(wall.getOffset());
            BigDecimal span = side % 2 == 1 ? room.getWidth() : room.getLength();
            if (offset.add(wall.getLength()).compareTo(span) > 0 || wall.getHeight().compareTo(room.getHeight()) > 0)
                throw new InvalidTemplateApplicationException("El tramo no cabe en el lado o altura del espacio");
            for (int j = 0; j < i; j++) {
                PhysicalWall other = candidates.get(j);
                if (sideIn(other, room) == side && overlaps(offset, wall.getLength(), offsetIn(other, room), other.getLength()))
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
    private PhysicalWallResponseDto response(PhysicalWall wall, Long viewRoomId) {
        BigDecimal area = netArea(wall);
        return new PhysicalWallResponseDto(PhysicalWallGeometryDto.from(wall, viewRoomId), area,
                area.multiply(wall.getThickness()).setScale(6, RoundingMode.HALF_UP),
                elements.findByPhysicalWallIdOrderById(wall.getId()).stream().map(mapper::toResponseDto).toList());
    }
}
