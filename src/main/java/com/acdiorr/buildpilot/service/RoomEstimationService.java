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
import java.util.*;

@Service
@RequiredArgsConstructor
public class RoomEstimationService {
    private final RoomRepository rooms;
    private final ConstructionElementRepository elements;
    private final ElementMaterialRepository materials;
    private final ElementMaterialService materialService;
    private final ConstructionElementMapper mapper;
    private final QuotationService quotations;
    private final StructuralChangeTracker structuralChanges;
    private final ProjectMutationLock mutationLock;

    @Transactional
    public List<ConstructionElementResponseDto> estimate(Long roomId, RoomEstimationRequestDto request) {
        mutationLock.lockProjectForRoom(roomId);
        Room room = rooms.findLockedById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
        if (room.getGeometryMode() != GeometryMode.LEGACY)
            throw new InvalidTemplateApplicationException("Este espacio usa muros físicos; administra sus tramos y caras sin generar piso o techo implícitos");
        // Legacy counts carry no measurements. Never silently interpret them as zero openings.
        if (room.getOpenings().isEmpty() &&
                ((room.getDoorCount() != null && room.getDoorCount() > 0) ||
                 (room.getWindowCount() != null && room.getWindowCount() > 0)) && request.getOpenings().isEmpty()) {
            throw new InvalidTemplateApplicationException("Measure existing doors/windows before estimating this room");
        }
        room.getOpenings().clear();
        room.getOpenings().addAll(request.getOpenings());
        synchronize(room, true);
        structuralChanges.changed(room.getProject());
        return elements.findByRoomId(roomId).stream().map(mapper::toResponseDto).toList();
    }

    /** Called inside room updates too. Recompute from source dimensions, never previous net area. */
    public void synchronize(Room room, boolean generate) {
        List<ConstructionElement> existing = elements.findByRoomId(room.getId());
        boolean managed = existing.stream().anyMatch(e -> e.getGenerationKey() != null);
        if (!generate && !managed) return;
        Map<String, BigDecimal> areas = calculateAreas(room);
        if (existing.stream().anyMatch(e -> e.getGenerationKey() == null)) {
            throw new InvalidTemplateApplicationException("Room has manual construction elements; reconcile them explicitly before automatic estimation");
        }
        for (var slot : areas.entrySet()) {
            ConstructionElement e = existing.stream().filter(x -> slot.getKey().equals(x.getGenerationKey()))
                    .findFirst().orElseGet(() -> ConstructionElement.builder().room(room)
                            .name(slot.getKey()).generationKey(slot.getKey())
                            .elementType(slot.getKey().startsWith("WALL") ? ElementType.WALL : ElementType.valueOf(slot.getKey()))
                            .unitMeasure(UnitMeasure.M2).build());
            e.setCalculatedArea(slot.getValue());
            e.setQuantity(slot.getValue());
            elements.save(e);
            if (e.getId() != null) {
                for (ElementMaterial em : materials.findByConstructionElementId(e.getId())) {
                    if(em.isManualQuantity()) continue;
                    if (em.getPerformancePerM2() == null) {
                        throw new InvalidTemplateApplicationException("Estimated materials require an explicit quantity per m²");
                    }
                    materialService.updateElementMaterial(em.getId(), ElementMaterialRequestDto.builder()
                            .requiredQuantity(slot.getValue().multiply(em.getPerformancePerM2()).setScale(4, java.math.RoundingMode.HALF_UP))
                            .performancePerM2(em.getPerformancePerM2()).wastePercentage(em.getWastePercentage()).notes(em.getNotes()).build());
                }
            }
        }
        room.setDoorCount((int) room.getOpenings().stream().filter(o -> o.getType() == RoomOpening.OpeningType.DOOR).count());
        room.setWindowCount((int) room.getOpenings().stream().filter(o -> o.getType() == RoomOpening.OpeningType.WINDOW).count());
        quotations.recalculateProjectQuotationIfExists(room.getProject().getId());
    }

    public static Map<String, BigDecimal> calculateAreas(Room room) {
        if (room.getShapeType() != RoomShapeType.RECTANGLE || !Integer.valueOf(4).equals(room.getWallCount())) {
            throw new InvalidTemplateApplicationException("Automatic estimation requires RECTANGLE with exactly 4 walls; other geometry awaits a business decision");
        }
        positive(room.getWidth(), "width"); positive(room.getLength(), "length"); positive(room.getHeight(), "height");
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        for (int wall = 1; wall <= 4; wall++) {
            BigDecimal span = wall % 2 == 1 ? room.getWidth() : room.getLength();
            BigDecimal deduction = BigDecimal.ZERO;
            BigDecimal occupiedWidth = BigDecimal.ZERO;
            for (RoomOpening opening : room.getOpenings()) {
                if (opening == null || opening.getWallNumber() == null || opening.getWallNumber() < 1 || opening.getWallNumber() > 4 || opening.getType() == null)
                    throw new InvalidTemplateApplicationException("Each opening requires type and wall number 1..4");
                positive(opening.getWidth(), "opening width"); positive(opening.getHeight(), "opening height");
                if (opening.getWallNumber() != wall) continue;
                if (opening.getWidth().compareTo(span) > 0 || opening.getHeight().compareTo(room.getHeight()) > 0)
                    throw new InvalidTemplateApplicationException("Opening dimensions exceed wall " + wall);
                deduction = deduction.add(opening.getWidth().multiply(opening.getHeight()));
                occupiedWidth = occupiedWidth.add(opening.getWidth());
            }
            // No positions/overlap geometry in BP-002: openings are accounted as side-by-side.
            if (occupiedWidth.compareTo(span) > 0)
                throw new InvalidTemplateApplicationException("Combined opening widths exceed wall " + wall);
            BigDecimal net = span.multiply(room.getHeight()).subtract(deduction).setScale(4);
            positive(net, "net wall area");
            result.put("WALL_" + wall, net);
        }
        result.put("FLOOR", room.getWidth().multiply(room.getLength()).setScale(4));
        result.put("CEILING", result.get("FLOOR"));
        return result;
    }

    private static void positive(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0)
            throw new InvalidTemplateApplicationException(field + " must be greater than zero");
    }
}
