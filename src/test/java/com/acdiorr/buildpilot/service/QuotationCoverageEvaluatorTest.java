package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.QuotationCoverage.*;
import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QuotationCoverageEvaluatorTest {
    private static final Resource NOT_NEEDED = new Resource(false, null, null, null);
    private static BigDecimal n(String s) { return s == null ? null : new BigDecimal(s); }
    private static QuotationRoomDto.Element wall(long id, String quantity, String price) {
        var materials = price == null ? List.<QuotationRoomDto.MaterialLine>of() : List.of(
                new QuotationRoomDto.MaterialLine(id, id, "Block", "UNIT", n("10"), n("0"), n(quantity), n(price)));
        return new QuotationRoomDto.Element(id, "Muro " + id, "WALL", n(quantity), "M2",
                price == null ? n("0.00") : n(price), materials);
    }
    private static List<QuotationRoomDto> rooms(QuotationRoomDto.Element... elements) {
        return List.of(new QuotationRoomDto(8L, "Sala", 1L, "Planta baja", n("0"), List.of(elements)));
    }

    @Test void wallOnlyQuoteCanBeCompleteButExcludedFinishIsNotCharged() {
        var scope = new Scope("Solo muros", List.of(
                new Entry(1L, Disposition.INCLUDED, null, n("10"), true, new Resource(true,n("2"),"jornada",n("150")), NOT_NEEDED),
                new Entry(2L, Disposition.EXCLUDED, "Sin acabado", null, null, null, null)));
        var result = QuotationCoverageEvaluator.evaluate(scope, rooms(wall(1, "10.00", "200.00"), wall(2, "10", "75.00")));
        assertTrue(result.summary().complete());
        assertEquals(Status.QUOTED, result.summary().items().get(0).status());
        assertEquals(Status.EXCLUDED, result.summary().items().get(1).status());
        assertEquals(n("200.00"), result.materialCost());
        assertEquals(n("300.00"), result.laborCost());
        assertEquals(n("0.00"), result.equipmentCost());
        assertEquals(1, result.pricedRooms().get(0).elements().size());
    }

    @Test void missingResourcesAndGeometryAreDifferentPendingReasons() {
        var scope = new Scope("Muros", List.of(new Entry(1L, Disposition.INCLUDED, null, n("10"), true, null,
                new Resource(true,n("2"),"día",null))));
        var review = QuotationCoverageEvaluator.evaluate(scope, rooms(wall(1,"12",null))).summary();
        assertFalse(review.complete());
        var item = review.items().get(0);
        assertEquals("Planta baja / Sala",item.location());
        assertEquals(Status.PENDING,item.status());
        assertTrue(item.pending().stream().anyMatch(s -> s.contains("medida actual")));
        assertTrue(item.pending().stream().anyMatch(s -> s.contains("materiales")));
        assertTrue(item.pending().stream().anyMatch(s -> s.contains("mano de obra")));
        assertTrue(item.pending().stream().anyMatch(s -> s.contains("tarifa de equipo")));
    }

    @Test void legacyBudgetHasNoInventedScopeOrClassification() {
        var r = QuotationCoverageEvaluator.evaluate(null,rooms(wall(1,"10","100.00")));
        assertFalse(r.summary().complete());
        assertEquals(Status.UNDEFINED, r.summary().items().get(0).status());
        assertEquals(n("100.00"), r.materialCost());
    }

    @Test void scopedQuoteDoesNotChargeUnclassifiedWork() {
        var result = QuotationCoverageEvaluator.evaluate(new Scope("Solo muros", List.of()),rooms(wall(1,"10","100.00")));
        assertFalse(result.summary().complete());
        assertEquals(Status.UNDEFINED, result.summary().items().get(0).status());
        assertEquals(n("0.00"), result.materialCost());
    }

    @Test void noAppliesNeedsExplanationAndADeletedIncludedItemCannotBeComplete() {
        var scope = new Scope("Muros", List.of(
                new Entry(91L, Disposition.INCLUDED,null,n("10"),true,NOT_NEEDED,NOT_NEEDED),
                new Entry(1L, Disposition.NOT_APPLICABLE,null,null,null,null,null)));
        var review = QuotationCoverageEvaluator.evaluate(scope,rooms(wall(1,"10","100.00")));
        assertFalse(review.summary().complete());
        assertTrue(review.summary().pending().stream().anyMatch(s->s.contains("#91")));
        assertFalse(review.summary().items().get(0).pending().isEmpty());
        assertEquals(n("0.00"),review.materialCost());
    }
}
