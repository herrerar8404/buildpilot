package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.entity.ElementMaterial;
import com.acdiorr.buildpilot.entity.ConstructionElement;
import com.acdiorr.buildpilot.repository.ConstructionElementRepository;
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
    private final ConstructionElementRepository elements;
    private final ElementMaterialRepository materialRepository;
    private final com.acdiorr.buildpilot.recipe.RecipeService recipes;

    @Transactional(readOnly = true)
    public List<QuotationRoomDto> getRooms(Long projectId) {
        // Two bounded fetch queries, including empty rooms/elements; no nested lazy collection walk.
        var rooms = roomRepository.findWithElementsByProjectId(projectId);
        var byElement = materialRepository.findForQuotation(projectId).stream()
                .collect(Collectors.groupingBy(line -> line.getConstructionElement().getId()));
        var result = new java.util.ArrayList<QuotationRoomDto>();
        for (var room : rooms) {
            var level = room.getLevel();
            result.add(group(room.getId(),room.getName(),level.getId(),level.getName(),room.getElements(),byElement));
        }
        var exterior = elements.findExterior(projectId).stream().collect(Collectors.groupingBy(ConstructionElement::getExteriorLevel,
            java.util.LinkedHashMap::new, Collectors.toList()));
        exterior.forEach((level,parts) -> {
            boolean stairs=parts.stream().anyMatch(e->e.getElementType()==com.acdiorr.buildpilot.entity.enums.ElementType.STAIR_COMPONENT);
            boolean outside=parts.stream().anyMatch(e->e.getElementType()!=com.acdiorr.buildpilot.entity.enums.ElementType.STAIR_COMPONENT);
            String name=stairs ? (outside ? "Obra exterior y escaleras" : "Escaleras") : "Obra exterior";
            result.add(group(-level.getId(),name,level.getId(),level.getName(),parts,byElement));
        });
        return List.copyOf(result);
    }

    private QuotationRoomDto group(Long id,String name,Long levelId,String levelName,List<ConstructionElement> elements,
                                   java.util.Map<Long,List<ElementMaterial>> byElement) {
        var rows = elements.stream().sorted(java.util.Comparator.comparing(ConstructionElement::getId)).map(element -> {
            var lines = byElement.getOrDefault(element.getId(),List.of()).stream().map(this::toLine).toList();
            var total = lines.stream().map(QuotationRoomDto.MaterialLine::calculatedCost).filter(java.util.Objects::nonNull)
                .reduce(new BigDecimal("0.00"),BigDecimal::add);
            var recipe = recipes.application(element.getId());
            if (recipe!=null) total=total.add(recipe.snapshot().report().materials());
            var unit=element.getUnitMeasure();
            var quantity = unit==com.acdiorr.buildpilot.entity.enums.UnitMeasure.M || element.getExteriorLevel()!=null
                || element.getCalculatedArea()==null ? element.getQuantity() : element.getCalculatedArea();
            return new QuotationRoomDto.Element(element.getId(),element.getName(),element.getElementType().name(),
                quantity,unit==null?null:unit.name(),total,lines,recipe);
        }).toList();
        var total=rows.stream().map(QuotationRoomDto.Element::materialCost).reduce(new BigDecimal("0.00"),BigDecimal::add);
        return new QuotationRoomDto(id,name,levelId,levelName,total,rows);
    }

    private QuotationRoomDto.MaterialLine toLine(ElementMaterial line) {
        return new QuotationRoomDto.MaterialLine(line.getId(), line.getMaterial().getId(),
                line.getMaterial().getName(), line.getMaterial().getUnitMeasure().name(),
                line.getRequiredQuantity(), line.getWastePercentage(), line.getFinalQuantity(),
                line.getCalculatedCost(),line.getQuantityMode()==null?null:line.getQuantityMode().name(),line.getQuantityProvenance(),line.getUnitPriceOverride(),line.getEstimatedUnitPrice(),line.getBasisArea());
    }
}
