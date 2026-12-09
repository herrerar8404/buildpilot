package com.acdiorr.buildpilot.finance;

import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.exception.QuotationValidationException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import static com.acdiorr.buildpilot.finance.CommercialPricing.*;
import static org.junit.jupiter.api.Assertions.*;

class CommercialPricingTest {
    private static BigDecimal n(String value){return new BigDecimal(value);}
    private static Adjustment fixed(String value){return new Adjustment(Mode.FIXED,n(value));}
    private static Adjustment rate(String value){return new Adjustment(Mode.PERCENT,n(value));}

    @Test void calculatesOnlyContractorDirectCostsInCorrectOrderAndKeepsClientQuantity(){
        var settings=validate(new Settings(rate("10"),rate("20"),fixed("67.20"),List.of(new Tax("Prueba",n("10"))),
                Map.of("M:7:1",new Supply(Supplier.CLIENT,Availability.NOT_ORDERED))));
        var lines=List.of(
            new QuotationRoomDto.MaterialLine(10L,1L,"Block","PIECE",n("12"),n("0"),n("12"),n("360")),
            new QuotationRoomDto.MaterialLine(11L,2L,"Mortero","M3",n("2"),n("0"),n("2"),n("120")));
        var rooms=List.of(new QuotationRoomDto(1L,"Sala",1L,"PB",n("480"),
                List.of(new QuotationRoomDto.Element(7L,"Muro","WALL",n("12"),"M2",n("480"),lines))));
        var p=calculate(settings,rooms,n("600"),n("240"));
        assertEquals(n("360.00"),p.clientMaterialsReference());
        assertEquals(n("120.00"),p.contractorMaterials());
        assertEquals(n("960.00"),p.indirect().base());
        assertEquals(n("1056.00"),p.profit().base());
        assertEquals(n("1200.00"),p.taxes().get(0).base());
        assertEquals(n("1320.00"),p.total());
        assertEquals(n("12"),p.materials().get(0).quantity());
        assertEquals(Availability.NOT_ORDERED,p.materials().get(0).availability());
    }

    @Test void fixedAmountsAreNotReinterpretedAndTaxLinesRoundToCents(){
        var settings=validate(new Settings(fixed("2"),fixed("3"),rate("10"),
                List.of(new Tax("Uno",n("5")),new Tax("Dos",n("5"))),Map.of()));
        var p=calculate(settings,List.of(),n("6"),null);
        assertEquals(n("9.90"),p.taxBase());
        assertEquals(n("0.50"),p.taxes().get(0).amount());
        assertEquals(n("0.50"),p.taxes().get(1).amount());
        assertEquals(n("10.90"),p.total());
    }

    @Test void rejectsInvalidDiscountNegativeAndDuplicateTax(){
        assertThrows(QuotationValidationException.class,()->calculate(
                validate(new Settings(fixed("0"),fixed("0"),fixed("11"),List.of(),Map.of())),List.of(),n("10"),null));
        assertThrows(QuotationValidationException.class,()->validate(
                new Settings(fixed("-1"),fixed("0"),fixed("0"),List.of(),Map.of())));
        assertThrows(QuotationValidationException.class,()->validate(new Settings(fixed("0"),fixed("0"),fixed("0"),
                List.of(new Tax("Prueba",n("1")),new Tax(" prueba ",n("2"))),Map.of())));
    }
}
