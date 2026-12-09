package com.acdiorr.buildpilot.mapper;

import com.acdiorr.buildpilot.dto.QuotationRequestDto;
import com.acdiorr.buildpilot.dto.QuotationResponseDto;
import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.entity.Quotation;
import org.springframework.stereotype.Component;

@Component
@lombok.RequiredArgsConstructor
public class QuotationMapper {
    private final com.acdiorr.buildpilot.service.QuotationDetailService details;

    public Quotation toEntity(QuotationRequestDto dto, Project project) {
        return Quotation.builder()
                .project(project)
                .laborCost(dto.getLaborCost())
                .indirectCost(dto.getIndirectCost())
                .profitMargin(dto.getProfitMargin())
                .notes(dto.getNotes())
                .coverageScope(dto.getCoverageScope())
                .build();
    }

    public QuotationResponseDto toResponseDto(Quotation quotation) {
        var rooms = details.getRooms(quotation.getProject().getId());
        var coverage = com.acdiorr.buildpilot.service.QuotationCoverageEvaluator.evaluate(quotation.getCoverageScope(), rooms);
        return toResponseDto(quotation, rooms, coverage);
    }

    public QuotationResponseDto toResponseDto(Quotation quotation, java.util.List<com.acdiorr.buildpilot.dto.QuotationRoomDto> rooms,
                                               com.acdiorr.buildpilot.dto.QuotationCoverage.Evaluation eval) {
        boolean scoped = quotation.getCoverageScope() != null;
        var pending=new java.util.ArrayList<>(eval.summary().pending());
        if(quotation.getBasisWarnings()!=null) pending.addAll(quotation.getBasisWarnings());
        var summary=new com.acdiorr.buildpilot.dto.QuotationCoverage.Summary(eval.summary().complete()&&pending.isEmpty(),java.util.List.copyOf(pending),eval.summary().items());
        return QuotationResponseDto.builder()
                .id(quotation.getId())
                .materialCost(quotation.getMaterialCost())
                .laborCost(scoped ? eval.laborCost() : quotation.getLaborCost())
                .legacyLaborCost(quotation.getLaborCost())
                .equipmentCost(eval.equipmentCost())
                .coverageScope(quotation.getCoverageScope())
                .coverage(summary)
                .basisVersionId(quotation.getBasisVersionId()).basisWarnings(quotation.getBasisWarnings())
                .coverageInventory(rooms)
                .indirectCost(quotation.getIndirectCost())
                .profitMargin(quotation.getProfitMargin())
                .subtotal(quotation.getSubtotal())
                .totalCost(quotation.getTotalCost())
                .notes(quotation.getNotes())
                .profitAmount(quotation.getTotalCost().subtract(quotation.getSubtotal()))
                .rooms(eval.pricedRooms())
                .createdAt(quotation.getCreatedAt())
                .updatedAt(quotation.getUpdatedAt())
                .projectId(quotation.getProject().getId())
                .projectName(quotation.getProject().getProjectName())
                .build();
    }

    public void updateEntityFromDto(QuotationRequestDto dto, Quotation existing) {
        existing.setLaborCost(dto.getLaborCost());
        existing.setIndirectCost(dto.getIndirectCost());
        existing.setProfitMargin(dto.getProfitMargin());
        existing.setNotes(dto.getNotes());
        if (dto.getCoverageScope() != null) existing.setCoverageScope(dto.getCoverageScope());
    }
}

