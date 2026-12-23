package com.acdiorr.buildpilot.service;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService.*;

class QuotationStructuralPartialCoverageTest {
    @Test
    void usesFrozenResidualCentAndRejectsLegacyOrInconsistentBreakdown() {
        var rate = new Rate(new BigDecimal("0.33"), "Declarada");
        var rows = priceBeamAllocations(List.of(
                new BeamAllocation(1L, 1L, new BigDecimal("0.5"), List.of(1L), null, "Sala", "Baja"),
                new BeamAllocation(null, null, new BigDecimal("0.5"), List.of(2L), null, null, null)), rate);
        var lines = List.of(new Line("Columnas", "eje", BigDecimal.ONE, null, null),
                new Line("Trabes", "m", BigDecimal.ONE, rate, new BigDecimal("0.33")));
        var snapshot = new Snapshot("geometry-unit-rates-v1", "Preliminar", "MXN", lines, new BigDecimal("0.33"), List.of(), rows);
        assertTrue(QuotationStructuralEstimateService.supportsPartialCoverage(snapshot));
        assertEquals(new BigDecimal("0.17"), QuotationStructuralEstimateService.coveredBeamAmount(snapshot, List.of(0)));
        assertEquals(new BigDecimal("0.16"), QuotationStructuralEstimateService.coveredBeamAmount(snapshot, List.of(1)));
        assertFalse(QuotationStructuralEstimateService.supportsPartialCoverage(
                new Snapshot(snapshot.rule(), snapshot.notice(), snapshot.currency(), lines, snapshot.subtotal(), List.of(), List.of())));
        assertFalse(QuotationStructuralEstimateService.supportsPartialCoverage(
                new Snapshot(snapshot.rule(), snapshot.notice(), snapshot.currency(), lines, snapshot.subtotal(), List.of(),
                        List.of(rows.get(0), rows.get(0)))));
    }
}
