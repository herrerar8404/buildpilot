package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService.BeamAllocation;
import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService.Rate;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PreliminaryBeamAllocationTest {
    @Test
    void reconcilesRoundedAmountsIncludingUnassignedScope() {
        var a = new BeamAllocation(1L, 2L, new BigDecimal("0.505"), List.of(10L), null, null, null);
        var b = new BeamAllocation(null, null, new BigDecimal("0.505"), List.of(11L), null, null, null);
        var rows = List.of(a, b);
        assertEquals("Espacio #2 · Nivel #1", a.location());
        assertEquals("Proyecto (sin espacio asignado)", b.location());
        var priced = PreliminaryStructuralEstimateService.priceBeamAllocations(
                rows, new Rate(new BigDecimal("1.00"), "Prueba"));
        assertEquals(new BigDecimal("0.51"), priced.get(0).amount());
        assertEquals(new BigDecimal("0.50"), priced.get(1).amount());
        assertNull(priced.get(1).roomId());
        assertEquals(b.wallIds(), priced.get(1).wallIds());
        assertEquals(rows, PreliminaryStructuralEstimateService.priceBeamAllocations(rows, null));
    }
}
