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
    private final StructuralChangeTracker structuralChanges;
    private final com.acdiorr.buildpilot.trim.TrimSupportGuard trimSupports;
    private final com.acdiorr.buildpilot.stair.StairObstacles stairs;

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
        validateGeometry(room);
        structuralChanges.changed(room.getProject());
        room.setGeometryMode(GeometryMode.PHYSICAL_WALLS);
        room.setWallCount(0); room.setDoorCount(0); room.setWindowCount(0);
    }

    @Transactional
    public PhysicalWallResponseDto create(Long roomId, PhysicalWallRequestDto request) {
        Room room = lockRoom(roomId);
        structuralChanges.changed(room.getProject());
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
        structuralChanges.changed(room.getProject());
        requirePhysical(room);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        if (!wall.getRoom().getId().equals(roomId)) {
            var view=PlanGeometry.roomEdge(room,request.sideNumber());var source=PlanGeometry.roomEdge(wall.getRoom(),wall.getSideNumber());
            var start=view.at(request.offset());var end=view.at(request.offset().add(request.length()));
            BigDecimal offset=PlanGeometry.distance(Math.min(source.project(start),source.project(end)));
            boolean reversed=source.ux()*view.ux()+source.uy()*view.uy()<0;
            if(!PlanGeometry.withinTolerance(source.distance(start)) || !PlanGeometry.withinTolerance(source.distance(end)))
                throw new PhysicalWallConflictException("La edición debe permanecer en el mismo borde físico compartido.");
            var openings=reversed?mirrorInputs(request.openings(),request.length()):request.openings();
            request=new PhysicalWallRequestDto(request.name(),wall.getSideNumber(),offset,request.length(),request.height(),request.thickness(),request.structuralRole(),openings);
        }
        if (!wall.getSideNumber().equals(request.sideNumber()) || wall.getOffset().compareTo(request.offset()) != 0
            || wall.getLength().compareTo(request.length()) != 0 || wall.getHeight().compareTo(request.height()) != 0) trimSupports.wall(wallId);
        apply(wall,request);
        if(wall.getSharedRoom()!=null) {
            var source=PlanGeometry.roomEdge(wall.getRoom(),wall.getSideNumber());var target=PlanGeometry.roomEdge(wall.getSharedRoom(),wall.getSharedSideNumber());
            wall.setSharedOffset(PlanGeometry.distance(Math.min(target.project(source.at(wall.getOffset())),target.project(source.at(wall.getOffset().add(wall.getLength()))))));
        }
        synchronize(room, false);
        walls.flush();
        return response(wall, roomId);
    }

    @Transactional
    public void delete(Long roomId, Long wallId, boolean deleteMaterials) {
        Room room = lockRoom(roomId);
        structuralChanges.changed(room.getProject());
        requirePhysical(room);
        PhysicalWall wall = walls.findByIdAndRoomId(wallId, roomId).orElseThrow(() -> new PhysicalWallNotFoundException(wallId));
        trimSupports.wall(wallId);
        if (wall.getSharedRoom() != null)
            throw new PhysicalWallConflictException("Desvincula primero el muro compartido; eliminarlo afectaría a otra habitación.");
        var components = elements.findByPhysicalWallIdOrderById(wallId);
        if (!deleteMaterials && components.stream().anyMatch(e -> materials.existsByConstructionElementId(e.getId())||elements.existsRecipeUse(e.getId())))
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
                        if(material.isManualQuantity()) continue;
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

    private void requireResolvedAdjustments(PhysicalWall wall) {
        for(var e:elements.findByPhysicalWallIdOrderById(wall.getId())) {
            if(elements.existsRecipeUse(e.getId()) || materials.findByConstructionElementId(e.getId()).stream().anyMatch(m->m.isManualQuantity()||m.getUnitPriceOverride()!=null))
                throw new PhysicalWallConflictException("El muro tiene ajustes manuales o recetas aplicadas. Revisa sus efectos y resuelve esos vínculos antes de dividir o fusionar el componente; no se reemplazan automáticamente.");
        }
    }

    /** Manual, transactional linking. The source body is authoritative; conflicting recipes are never summed. */
    @Transactional
    public PhysicalWallResponseDto share(Long roomId, Long wallId, ShareWallRequestDto request) {
        Room owner = lockRoom(roomId);
        structuralChanges.changed(owner.getProject());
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
        requireResolvedAdjustments(wall);
        if(receiver!=null) requireResolvedAdjustments(receiver);
        split(wall, request.from(), request.length());
        if (receiver != null) {
            split(receiver, request.targetOffset().subtract(receiver.getOffset()), request.length());
            ConstructionElement face = component(receiver, PhysicalWall.Component.FACE_A);
            ConstructionElement opposite = component(wall, PhysicalWall.Component.FACE_B);
            if (hasMaterials(face) && hasMaterials(opposite))
                throw new PhysicalWallConflictException("Ambos muros tienen acabados para la misma cara. Concilia uno antes de vincular.");
            var sourceEdge=PlanGeometry.roomEdge(owner,wall.getSideNumber());var targetEdge=PlanGeometry.roomEdge(target,request.targetSideNumber());
            if(sourceEdge.ux()*targetEdge.ux()+sourceEdge.uy()*targetEdge.uy()<0) mirrorOpenings(receiver);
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
        structuralChanges.changed(owner.getProject());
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
        deleting.forEach(trimSupports::room);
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
                if(PlanGeometry.reversed(wall)) mirrorOpenings(wall);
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
    private int sideIn(PhysicalWall wall, Room room) { return wall.getRoom().getId().equals(room.getId()) ? wall.getSideNumber() : wall.getSharedSideNumber(); }
    private BigDecimal offsetIn(PhysicalWall wall, Room room) { return wall.getRoom().getId().equals(room.getId()) ? wall.getOffset() : wall.getSharedOffset(); }
    private List<PhysicalWallRequestDto.Opening> mirrorInputs(List<PhysicalWallRequestDto.Opening> input,BigDecimal length) {
        return input.stream().map(o -> new PhysicalWallRequestDto.Opening(o.id(),o.type(),length.subtract(o.x()).subtract(o.width()).setScale(4,RoundingMode.HALF_UP),o.y(),o.width(),o.height())).toList();
    }
    private void mirrorOpenings(PhysicalWall wall) {
        for(WallOpening opening:wall.getOpenings())opening.setX(wall.getLength().subtract(opening.getX()).subtract(opening.getWidth()).setScale(4,RoundingMode.HALF_UP));
    }
    /** Preserve existing physical segments on matching local edges; never silently relocate budgeted walls. */
    public void remapContour(Room room,List<PlanGeometry.Edge> oldEdges) {
        var next=PlanGeometry.localEdges(room);
        for(PhysicalWall wall:walls.findByRoomIdOrderById(room.getId())) {
            int oldSide=sideIn(wall,room);
            if(oldSide<1 || oldSide>oldEdges.size())throw new PhysicalWallConflictException("Completa el lado del muro #"+wall.getId()+" antes de cambiar el contorno.");
            var old=oldEdges.get(oldSide-1);var start=old.at(offsetIn(wall,room));var end=old.at(offsetIn(wall,room).add(wall.getLength()));
            var matching=next.stream().filter(edge -> PlanGeometry.withinTolerance(edge.distance(start)) && PlanGeometry.withinTolerance(edge.distance(end))
                    && Math.min(edge.project(start),edge.project(end))>=-PlanGeometry.EPS
                    && Math.max(edge.project(start),edge.project(end))<=edge.length().doubleValue()+PlanGeometry.EPS
                    && (old.ux()*edge.ux()+old.uy()*edge.uy())*old.interiorSign()*edge.interiorSign()>0.999999).findFirst()
                    .orElseThrow(() -> new PhysicalWallConflictException("El nuevo contorno deja fuera el muro #"+wall.getId()+" del lado "+oldSide+". Ajusta sus tramos o resuelve el vínculo antes; no se eliminan materiales."));
            BigDecimal offset=PlanGeometry.distance(Math.min(matching.project(start),matching.project(end)));
            if(wall.getRoom().getId().equals(room.getId())) {
                if(old.ux()*matching.ux()+old.uy()*matching.uy()<0)mirrorOpenings(wall);
                wall.setSideNumber(matching.number());wall.setOffset(offset);
            } else {wall.setSharedSideNumber(matching.number());wall.setSharedOffset(offset);}
        }
    }
    private void validateShared(PhysicalWall wall) {
        Room target=wall.getSharedRoom();if(target==null)return;Room owner=wall.getRoom();requirePhysical(target);
        if(owner.getId().equals(target.getId()) || !owner.getProject().getId().equals(target.getProject().getId()) || !owner.getLevel().getId().equals(target.getLevel().getId()))
            throw new PhysicalWallConflictException("Un muro solo puede compartir dos habitaciones distintas del mismo proyecto y planta.");
        var a=PlanGeometry.roomEdge(owner,wall.getSideNumber());var b=PlanGeometry.roomEdge(target,wall.getSharedSideNumber());
        var a0=a.at(wall.getOffset());var a1=a.at(wall.getOffset().add(wall.getLength()));
        var b0=b.at(wall.getSharedOffset());var b1=b.at(wall.getSharedOffset().add(wall.getLength()));
        boolean aligned=(PlanGeometry.withinTolerance(a0.distance(b0)) && PlanGeometry.withinTolerance(a1.distance(b1)))
                || (PlanGeometry.withinTolerance(a0.distance(b1)) && PlanGeometry.withinTolerance(a1.distance(b0)));
        double normals=(a.ux()*b.ux()+a.uy()*b.uy())*a.interiorSign()*b.interiorSign();
        if(!aligned || normals>-0.999999)
            throw new PhysicalWallConflictException("Muro #"+wall.getId()+" entre «"+owner.getName()+"» (#"+owner.getId()+") y «"+target.getName()+"» (#"+target.getId()+"): los tramos deben coincidir en coordenadas con interiores a lados opuestos. Corrige ubicación o lados antes de guardar.");
        if(wall.getSharedOffset().signum()<0 || wall.getSharedOffset().add(wall.getLength()).doubleValue()>b.length().doubleValue()+PlanGeometry.EPS || wall.getHeight().compareTo(target.getHeight())>0)
            throw new PhysicalWallConflictException("El muro compartido no cabe en la habitación destino; concilia altura/longitud.");
    }
    private boolean sameOpenings(PhysicalWall a, PhysicalWall b) {
        java.util.function.Function<WallOpening,String> key = o -> o.getType()+":"+o.getX().stripTrailingZeros()+":"+o.getY().stripTrailingZeros()+":"+o.getWidth().stripTrailingZeros()+":"+o.getHeight().stripTrailingZeros();
        return a.getOpenings().stream().map(key).sorted().toList().equals(b.getOpenings().stream().map(key).sorted().toList());
    }

    /** The selected middle segment keeps its IDs; remaining segments retain measured openings and recipes. */
    private void split(PhysicalWall selected, BigDecimal from, BigDecimal length) {
        if (from.signum() == 0 && length.compareTo(selected.getLength()) == 0) return;
        trimSupports.wall(selected.getId());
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
        validateGeometry(room);
    }

    private void validateGeometry(Room room) { PlanGeometry.validate(room); }

    public void validateForPlan(Room room, List<PhysicalWall> candidates) { validate(room,candidates); }

    private void validate(Room room, List<PhysicalWall> candidates) {
        validateGeometry(room);
        for (int i = 0; i < candidates.size(); i++) {
            PhysicalWall wall = candidates.get(i);
            validateShared(wall);
            int side = sideIn(wall, room);
            BigDecimal offset = offsetIn(wall, room);
            nonnegative(offset);
            if (wall.getSideNumber() == null || wall.getSideNumber() < 1 || wall.getSideNumber() > PlanGeometry.localEdges(wall.getRoom()).size())
                throw new InvalidTemplateApplicationException("Lado de contorno inválido");
            positive(wall.getLength()); positive(wall.getHeight()); positive(wall.getThickness()); nonnegative(wall.getOffset());
            BigDecimal span = PlanGeometry.roomEdge(room,side).length();
            if (offset.add(wall.getLength()).doubleValue() > span.doubleValue()+PlanGeometry.EPS || wall.getHeight().compareTo(room.getHeight()) > 0)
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
                    throw new InvalidTemplateApplicationException("La abertura no cabe dentro del muro #"+wall.getId()+" (abertura "+(j+1)+", ID "+opening.getId()+").");
                for (int k = 0; k < j; k++) {
                    WallOpening other = openings.get(k);
                    if (overlaps(opening.getX(), opening.getWidth(), other.getX(), other.getWidth()) &&
                            overlaps(opening.getY(), opening.getHeight(), other.getY(), other.getHeight()))
                        throw new InvalidTemplateApplicationException("Las aberturas del muro #"+wall.getId()+" no pueden solaparse (aberturas "+(k+1)+" y "+(j+1)+").");
                }
            }
            stairs.requireWall(wall);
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
