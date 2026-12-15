package com.acdiorr.buildpilot.service.impl;

import com.acdiorr.buildpilot.dto.QuotationRequestDto;
import com.acdiorr.buildpilot.dto.QuotationResponseDto;
import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.entity.Quotation;
import com.acdiorr.buildpilot.exception.DuplicateQuotationException;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.exception.QuotationNotFoundException;
import com.acdiorr.buildpilot.exception.QuotationValidationException;
import com.acdiorr.buildpilot.mapper.QuotationMapper;
import com.acdiorr.buildpilot.repository.ElementMaterialRepository;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.repository.QuotationRepository;
import com.acdiorr.buildpilot.service.QuotationService;
import com.acdiorr.buildpilot.service.QuotationStructuralEstimateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class QuotationServiceImpl implements QuotationService {

    private static final int MONEY_SCALE = 2;
    private static final int PERCENT_DIVISION_SCALE = 6;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private final QuotationRepository quotationRepository;
    private final ProjectRepository projectRepository;
    private final ElementMaterialRepository elementMaterialRepository;
    private final QuotationMapper quotationMapper;
    private final com.acdiorr.buildpilot.service.QuotationDetailService details;
    private final QuotationStructuralEstimateService structuralEstimates;

    @Override
    @Transactional
    public QuotationResponseDto createQuotation(Long projectId, QuotationRequestDto request) {
        log.info("Creating quotation for project id: {}", projectId);

        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        if (quotationRepository.existsByProjectId(projectId)) {
            throw new DuplicateQuotationException(projectId);
        }

        Quotation quotation = quotationMapper.toEntity(request, project);
        return calculateAndSave(quotation, projectId, true);
    }

    @Override
    @Transactional
    public QuotationResponseDto getByProject(Long projectId) {
        log.info("Fetching quotation for project id: {}", projectId);

        if (!projectRepository.existsById(projectId)) {
            throw new ProjectNotFoundException(projectId);
        }

        return recalculateProjectQuotationIfExists(projectId)
                .orElseThrow(() -> new QuotationNotFoundException("Quotation not found for project id: " + projectId));
    }

    @Override
    @Transactional
    public QuotationResponseDto getById(Long id) {
        log.info("Fetching quotation id: {}", id);
        Quotation quotation = quotationRepository.findLockedById(id)
                .orElseThrow(() -> new QuotationNotFoundException(id));
        return calculateAndSave(quotation, quotation.getProject().getId(), false);
    }

    @Override
    @Transactional
    public QuotationResponseDto updateQuotation(Long id, QuotationRequestDto request) {
        log.info("Updating quotation id: {}", id);
        Quotation existing = quotationRepository.findLockedById(id)
                .orElseThrow(() -> new QuotationNotFoundException(id));

        quotationMapper.updateEntityFromDto(request, existing);
        return calculateAndSave(existing, existing.getProject().getId(), request.getCoverageScope() != null);
    }

    @Override
    @Transactional
    public Optional<QuotationResponseDto> recalculateProjectQuotationIfExists(Long projectId) {
        log.info("Recalculating quotation for project id={} if it exists", projectId);

        return quotationRepository.findLockedByProjectId(projectId)
                .map(quotation -> calculateAndSave(quotation, projectId, false));
    }

    @Override
    @Transactional
    public void deleteQuotation(Long id) {
        log.info("Deleting quotation id: {}", id);
        if (quotationRepository.findLockedById(id).isEmpty()) {
            throw new QuotationNotFoundException(id);
        }
        quotationRepository.deleteById(id);
    }

    private QuotationResponseDto calculateAndSave(Quotation quotation, Long projectId, boolean validateScope) {
        if (quotation.getCoverageScope() == null && quotation.getCommercialSettings() == null) {
            applyFinancialCalculations(quotation, elementMaterialRepository.sumCalculatedCostByProjectId(projectId),
                    quotation.getLaborCost(), BigDecimal.ZERO);
            return structuralEstimates.present(projectId, quotationMapper.toResponseDto(quotationRepository.save(quotation)));
        }
        var rooms = details.getRooms(projectId);
        if (validateScope) {
            var available = rooms.stream().flatMap(room -> room.elements().stream())
                    .map(com.acdiorr.buildpilot.dto.QuotationRoomDto.Element::id)
                    .collect(java.util.stream.Collectors.toSet());
            var seen = new java.util.HashSet<Long>();
            for (var entry : quotation.getCoverageScope().entries()) {
                if (!available.contains(entry.elementId()) || !seen.add(entry.elementId()))
                    throw new QuotationValidationException(
                            "Elemento de cobertura desconocido o duplicado: " + entry.elementId());
            }
        }
        var eval = com.acdiorr.buildpilot.service.QuotationCoverageEvaluator.evaluate(quotation.getCoverageScope(), rooms);
        if (quotation.getCommercialSettings() != null) {
            var labor = quotation.getCoverageScope() == null ? quotation.getLaborCost() : eval.laborCost();
            var pricing = com.acdiorr.buildpilot.finance.CommercialPricing.calculate(
                    quotation.getCommercialSettings(), eval.pricedRooms(), labor, eval.equipmentCost());
            quotation.setMaterialCost(pricing.contractorMaterials());
            quotation.setSubtotal(pricing.subtotal());
            quotation.setTotalCost(pricing.total());
            var dto = quotationMapper.toResponseDto(quotationRepository.save(quotation), rooms, eval);
            com.acdiorr.buildpilot.finance.CommercialPricing.present(dto, quotation.getCommercialSettings(), pricing);
            return structuralEstimates.present(projectId, dto);
        }
        applyFinancialCalculations(quotation, eval.materialCost(), eval.laborCost(), eval.equipmentCost());
        return structuralEstimates.present(projectId, quotationMapper.toResponseDto(quotationRepository.save(quotation), rooms, eval));
    }

    private void applyFinancialCalculations(Quotation quotation, BigDecimal materialCost, BigDecimal scopedLabor, BigDecimal equipmentCost) {
        if (materialCost == null) {
            materialCost = BigDecimal.ZERO;
        }
        materialCost = materialCost.setScale(MONEY_SCALE, ROUNDING);

        BigDecimal laborCost = normalizeMoney(scopedLabor);
        BigDecimal indirectCost = normalizeMoney(quotation.getIndirectCost());
        BigDecimal profitMargin = quotation.getProfitMargin() == null
                ? BigDecimal.ZERO
                : quotation.getProfitMargin();

        BigDecimal subtotal = materialCost
                .add(laborCost)
                .add(equipmentCost)
                .add(indirectCost)
                .setScale(MONEY_SCALE, ROUNDING);

        BigDecimal profitAmount = subtotal
                .multiply(profitMargin)
                .divide(BigDecimal.valueOf(100), PERCENT_DIVISION_SCALE, ROUNDING)
                .setScale(MONEY_SCALE, ROUNDING);

        BigDecimal totalCost = subtotal
                .add(profitAmount)
                .setScale(MONEY_SCALE, ROUNDING);

        if (quotation.getCoverageScope() != null && totalCost.compareTo(new BigDecimal("999999999999.99")) > 0)
            throw new QuotationValidationException(
                    "El total de la cotización excede el límite monetario permitido.");

        quotation.setMaterialCost(materialCost);
        quotation.setLaborCost(normalizeMoney(quotation.getLaborCost()));
        quotation.setIndirectCost(indirectCost);
        quotation.setProfitMargin(profitMargin.setScale(2, ROUNDING));
        quotation.setSubtotal(subtotal);
        quotation.setTotalCost(totalCost);
    }

    private BigDecimal normalizeMoney(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(MONEY_SCALE, ROUNDING);
        }
        return value.setScale(MONEY_SCALE, ROUNDING);
    }
}

