package com.acdiorr.buildpilot.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * DTO used for quotation API responses.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuotationResponseDto {

    private com.acdiorr.buildpilot.finance.CommercialPricing.Settings commercialSettings;
    private com.acdiorr.buildpilot.finance.CommercialPricing.Result commercialPricing;

    private com.acdiorr.buildpilot.service.QuotationStructuralEstimateService.Summary structuralEstimate;

    private Long id;
    private Long basisVersionId;
    @Builder.Default private java.util.List<String> basisWarnings=java.util.List.of();

    private BigDecimal materialCost;
    private BigDecimal laborCost;
    private BigDecimal indirectCost;
    private BigDecimal profitMargin;
    private BigDecimal subtotal;
    private BigDecimal totalCost;
    private String notes;
    private BigDecimal profitAmount;
    private BigDecimal equipmentCost;
    private BigDecimal legacyLaborCost;
    private QuotationCoverage.Scope coverageScope;
    private QuotationCoverage.Summary coverage;
    @Builder.Default
    private java.util.List<QuotationRoomDto> coverageInventory = java.util.List.of();
    @Builder.Default
    private java.util.List<QuotationRoomDto> rooms = java.util.List.of();

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private Long projectId;
    private String projectName;
}

