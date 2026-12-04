package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.entity.ElementMaterial;
import com.acdiorr.buildpilot.repository.ElementMaterialRepository;
import com.acdiorr.buildpilot.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QuotationDetailService {
    private final RoomRepository roomRepository;
    private final ElementMaterialRepository materialRepository;
    private final com.acdiorr.buildpilot.recipe.RecipeService recipes;

    @Transactional(readOnly = true)
    public List<QuotationRoomDto> getRooms(Long projectId) {
        // Two bounded fetch queries, including empty rooms/elements; no nested lazy collection walk.
        var rooms = roomRepository.findWithElementsByProjectId(projectId);
        var byElement = materialRepository.findForQuotation(projectId).stream()
                .collect(Collectors.groupingBy(line -> line.getConstructionElement().getId()));
        return rooms.stream().map(room -> {
            var elements = room.getElements().stream()
                    .sorted(java.util.Comparator.comparing(com.acdiorr.buildpilot.entity.ConstructionElement::getId))
                    .map(element -> {
                        var lines = byElement.getOrDefault(element.getId(), List.of()).stream()
                                .map(this::toLine).toList();
                        var total = lines.stream().map(QuotationRoomDto.MaterialLine::calculatedCost).filter(java.util.Objects::nonNull)
                                .reduce(new BigDecimal("0.00"), BigDecimal::add);
                        var recipe=recipes.application(element.getId());
                        if(recipe!=null) total=total.add(recipe.snapshot().report().materials());
                        return new QuotationRoomDto.Element(element.getId(), element.getName(),
                                element.getElementType().name(),
                                element.getCalculatedArea() != null ? element.getCalculatedArea() : element.getQuantity(),
                                element.getUnitMeasure() == null ? null : element.getUnitMeasure().name(), total, lines, recipe);
                    }).toList();
            var total = elements.stream().map(QuotationRoomDto.Element::materialCost)
                    .reduce(new BigDecimal("0.00"), BigDecimal::add);
            return new QuotationRoomDto(room.getId(), room.getName(), room.getLevel().getId(), room.getLevel().getName(), total, elements);
        }).toList();
    }

    private QuotationRoomDto.MaterialLine toLine(ElementMaterial line) {
        return new QuotationRoomDto.MaterialLine(line.getId(), line.getMaterial().getId(),
                line.getMaterial().getName(), line.getMaterial().getUnitMeasure().name(),
                line.getRequiredQuantity(), line.getWastePercentage(), line.getFinalQuantity(),
                line.getCalculatedCost(),line.getQuantityMode()==null?null:line.getQuantityMode().name(),line.getQuantityProvenance(),line.getUnitPriceOverride(),line.getEstimatedUnitPrice(),line.getBasisArea());
    }
}
