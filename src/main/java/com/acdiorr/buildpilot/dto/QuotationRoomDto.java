package com.acdiorr.buildpilot.dto;

import java.math.BigDecimal;
import java.util.List;

/** Read-only breakdown of the persisted estimate; never reprices catalog materials. */
public record QuotationRoomDto(Long id, String name, Long levelId, String levelName, BigDecimal materialCost,
                               List<Element> elements) {
    public record Element(Long id, String name, String elementType, BigDecimal quantity,
                          String unitMeasure, BigDecimal materialCost, List<MaterialLine> materials,
                          com.acdiorr.buildpilot.recipe.RecipeModels.Application recipe) {
        public Element(Long id, String name, String elementType, BigDecimal quantity, String unitMeasure,
                       BigDecimal materialCost, List<MaterialLine> materials) {
            this(id,name,elementType,quantity,unitMeasure,materialCost,materials,null);
        }
    }
    public record MaterialLine(Long id, Long materialId, String name, String unitMeasure,
                               BigDecimal requiredQuantity, BigDecimal wastePercentage,
                               BigDecimal finalQuantity, BigDecimal calculatedCost,
                               String quantityMode,String provenance,BigDecimal priceOverride,BigDecimal estimatedUnitPrice,BigDecimal basisArea) {
        public MaterialLine(Long id,Long materialId,String name,String unitMeasure,BigDecimal requiredQuantity,
                BigDecimal wastePercentage,BigDecimal finalQuantity,BigDecimal calculatedCost) {
            this(id,materialId,name,unitMeasure,requiredQuantity,wastePercentage,finalQuantity,calculatedCost,null,null,null,null,null);
        }
    }
}
