package com.acdiorr.buildpilot.service.impl;

import com.acdiorr.buildpilot.dto.ElementMaterialRequestDto;
import com.acdiorr.buildpilot.dto.ElementMaterialResponseDto;
import com.acdiorr.buildpilot.entity.ConstructionElement;
import com.acdiorr.buildpilot.entity.ElementMaterial;
import com.acdiorr.buildpilot.entity.Material;
import com.acdiorr.buildpilot.exception.ConstructionElementNotFoundException;
import com.acdiorr.buildpilot.exception.DuplicateElementMaterialException;
import com.acdiorr.buildpilot.exception.ElementMaterialNotFoundException;
import com.acdiorr.buildpilot.exception.MaterialNotFoundException;
import com.acdiorr.buildpilot.mapper.ElementMaterialMapper;
import com.acdiorr.buildpilot.repository.ConstructionElementRepository;
import com.acdiorr.buildpilot.repository.ElementMaterialRepository;
import com.acdiorr.buildpilot.repository.MaterialRepository;
import com.acdiorr.buildpilot.service.ElementMaterialService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ElementMaterialServiceImpl implements ElementMaterialService {

    private static final int QUANTITY_SCALE = 4;
    private static final int COST_SCALE     = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private final ElementMaterialRepository elementMaterialRepository;
    private final ConstructionElementRepository constructionElementRepository;
    private final MaterialRepository materialRepository;
    private final ElementMaterialMapper elementMaterialMapper;
    private final com.acdiorr.buildpilot.repository.RoomRepository roomRepository;
    private final com.acdiorr.buildpilot.service.ProjectMutationLock mutationLock;

    // ─── Create ──────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public ElementMaterialResponseDto createElementMaterial(Long constructionElementId,
                                                            Long materialId,
                                                            ElementMaterialRequestDto request) {
        log.info("Assigning material id={} to construction element id={}", materialId, constructionElementId);

        ConstructionElement element = resolveConstructionElement(constructionElementId);
        if(constructionElementRepository.existsRecipeUse(constructionElementId))
            throw new com.acdiorr.buildpilot.exception.QuotationValidationException("Este componente ya está presupuestado mediante receta; ajusta la aplicación para evitar duplicados.");
        Material material           = resolveMaterial(materialId);

        if (elementMaterialRepository.existsByConstructionElementIdAndMaterialId(
                constructionElementId, materialId)) {
            throw new DuplicateElementMaterialException(constructionElementId, materialId);
        }

        validateManual(request);
        ElementMaterial em = elementMaterialMapper.toEntity(request, element, material);
        applyCalculations(em, material);

        ElementMaterial saved = elementMaterialRepository.save(em);
        log.info("ElementMaterial created: id={}, finalQty={}, cost={}",
                saved.getId(), saved.getFinalQuantity(), saved.getCalculatedCost());
        return elementMaterialMapper.toResponseDto(saved);
    }

    // ─── Read ─────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<ElementMaterialResponseDto> getByConstructionElement(Long constructionElementId) {
        log.info("Fetching all materials for construction element id={}", constructionElementId);
        if (!constructionElementRepository.existsById(constructionElementId)) {
            throw new ConstructionElementNotFoundException(constructionElementId);
        }
        return elementMaterialRepository.findByConstructionElementId(constructionElementId)
                .stream()
                .map(elementMaterialMapper::toResponseDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ElementMaterialResponseDto getById(Long id) {
        log.info("Fetching ElementMaterial id={}", id);
        return elementMaterialRepository.findById(id)
                .map(elementMaterialMapper::toResponseDto)
                .orElseThrow(() -> new ElementMaterialNotFoundException(id));
    }

    // ─── Update ───────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public ElementMaterialResponseDto updateElementMaterial(Long id,
                                                            ElementMaterialRequestDto request) {
        log.info("Updating ElementMaterial id={}", id);
        lockLine(id);
        ElementMaterial existing = elementMaterialRepository.findById(id)
                .orElseThrow(() -> new ElementMaterialNotFoundException(id));

        validateManual(request);
        elementMaterialMapper.updateEntityFromDto(request, existing);
        applyCalculations(existing, existing.getMaterial());

        ElementMaterial saved = elementMaterialRepository.save(existing);
        log.info("ElementMaterial updated: id={}, finalQty={}, cost={}",
                saved.getId(), saved.getFinalQuantity(), saved.getCalculatedCost());
        return elementMaterialMapper.toResponseDto(saved);
    }

    // ─── Delete ───────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public void deleteElementMaterial(Long id) {
        log.info("Deleting ElementMaterial id={}", id);
        lockLine(id);
        if (!elementMaterialRepository.existsById(id)) {
            throw new ElementMaterialNotFoundException(id);
        }
        elementMaterialRepository.deleteById(id);
    }

    // ─── Business calculations ────────────────────────────────────────────────

    /**
     * Applies the two core business formulas:
     * <pre>
     *   finalQuantity   = requiredQuantity × (1 + wastePercentage / 100)
     *   calculatedCost  = finalQuantity    × material.unitPrice
     * </pre>
     * Both results are rounded to their respective DB scales before persisting.
     */
    private void validateManual(ElementMaterialRequestDto request) {
        if(request.getQuantityMode()==ElementMaterial.QuantityMode.MANUAL && (request.getQuantityProvenance()==null||request.getQuantityProvenance().isBlank()))
            throw new com.acdiorr.buildpilot.exception.QuotationValidationException("Indica la procedencia de la cantidad manual.");
    }
    private void applyCalculations(ElementMaterial em, Material material) {
        if(em.getQuantityMode()==null) em.setQuantityMode((em.getConstructionElement().getGenerationKey()!=null||em.getConstructionElement().getPhysicalWall()!=null||em.getConstructionElement().getHorizontalSurface()!=null)?ElementMaterial.QuantityMode.AUTO:ElementMaterial.QuantityMode.MANUAL);
        if(em.getQuantityProvenance()==null) em.setQuantityProvenance(em.isManualQuantity()?"Captura directa compatible; cantidad conservada":"Área del elemento por consumo por m²");
        if (!em.isManualQuantity()) {
            if (em.getPerformancePerM2() == null || em.getPerformancePerM2().signum() <= 0)
                throw new com.acdiorr.buildpilot.exception.InvalidTemplateApplicationException("Quantity per m² is required for estimated materials");
            BigDecimal area=em.getConstructionElement().getCalculatedArea();
            if(area==null) throw new com.acdiorr.buildpilot.exception.QuotationValidationException("Falta área real para cuantificar automáticamente; usa captura manual con procedencia.");
            em.setRequiredQuantity(area.multiply(em.getPerformancePerM2()).setScale(4, ROUNDING));
        }
        if (em.getRequiredQuantity() == null || em.getRequiredQuantity().signum() <= 0 ||
                (em.getWastePercentage() != null && em.getWastePercentage().signum() < 0))
            throw new com.acdiorr.buildpilot.exception.InvalidTemplateApplicationException("Quantities must be positive and waste nonnegative");
        BigDecimal waste = em.getWastePercentage() != null
                ? em.getWastePercentage()
                : BigDecimal.ZERO;

        // finalQuantity = requiredQuantity × (1 + waste / 100)
        BigDecimal wasteFactor = BigDecimal.ONE.add(
                waste.divide(BigDecimal.valueOf(100), QUANTITY_SCALE, ROUNDING));

        BigDecimal finalQty = em.getRequiredQuantity()
                .multiply(wasteFactor)
                .setScale(QUANTITY_SCALE, ROUNDING);

        // calculatedCost = finalQuantity × unitPrice
        BigDecimal cost = finalQty
                .multiply(em.getUnitPriceOverride()==null?material.getUnitPrice():em.getUnitPriceOverride())
                .setScale(COST_SCALE, ROUNDING);

        if(finalQty.compareTo(new BigDecimal("9999999999.9999"))>0 || cost.compareTo(new BigDecimal("99999999999999.99"))>0)
            throw new com.acdiorr.buildpilot.exception.QuotationValidationException("La cantidad o costo calculado del material excede el límite permitido.");
        em.setEstimatedUnitPrice(em.getUnitPriceOverride()==null?material.getUnitPrice():em.getUnitPriceOverride());
        em.setBasisArea(em.isManualQuantity()?null:em.getConstructionElement().getCalculatedArea());
        em.setFinalQuantity(finalQty);
        em.setCalculatedCost(cost);
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private ConstructionElement resolveConstructionElement(Long id) {
        Long roomId = constructionElementRepository.findRoomIdById(id).orElseThrow(() -> new ConstructionElementNotFoundException(id));
        mutationLock.lockProjectForRoom(roomId);
        roomRepository.findLockedById(roomId).orElseThrow(() -> new com.acdiorr.buildpilot.exception.RoomNotFoundException(roomId));
        return constructionElementRepository.findById(id)
                .orElseThrow(() -> new ConstructionElementNotFoundException(id));
    }

    private void lockLine(Long id) {
        Long roomId = elementMaterialRepository.findRoomIdById(id).orElseThrow(() -> new ElementMaterialNotFoundException(id));
        mutationLock.lockProjectForRoom(roomId);
        roomRepository.findLockedById(roomId).orElseThrow(() -> new com.acdiorr.buildpilot.exception.RoomNotFoundException(roomId));
    }

    private Material resolveMaterial(Long id) {
        return materialRepository.findById(id)
                .orElseThrow(() -> new MaterialNotFoundException(id));
    }
}

