package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.InvalidTemplateApplicationException;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RoomEstimationTest {
    static BigDecimal d(String n) { return new BigDecimal(n); }
    static Room room() { return Room.builder().width(d("4.00")).length(d("5.00")).height(d("3.00")).build(); }
    static RoomOpening opening(int wall, String width, String height) {
        return RoomOpening.builder().wallNumber(wall).type(RoomOpening.OpeningType.DOOR).width(d(width)).height(d(height)).build();
    }
    @Test void computesSixSurfacesAndDeductsOnlyTheMeasuredWall() {
        Room r = room(); r.getOpenings().add(opening(1,"1.00","2.00"));
        var a = RoomEstimationService.calculateAreas(r);
        assertEquals(6,a.size()); assertEquals(d("10.0000"), a.get("WALL_1"));
        assertEquals(d("15.0000"),a.get("WALL_2")); assertEquals(d("12.0000"),a.get("WALL_3"));
        assertEquals(d("20.0000"),a.get("FLOOR")); assertEquals(a.get("FLOOR"),a.get("CEILING"));
        assertEquals(a,RoomEstimationService.calculateAreas(r));
    }
    @Test void refusesToInventGeometryOrHeight() {
        for (RoomShapeType shape : List.of(RoomShapeType.OPEN_AREA,RoomShapeType.IRREGULAR)) {
            Room r = room(); r.setShapeType(shape);
            assertThrows(InvalidTemplateApplicationException.class, () -> RoomEstimationService.calculateAreas(r));
        }
        Room r = room(); r.setWallCount(3);
        assertThrows(InvalidTemplateApplicationException.class, () -> RoomEstimationService.calculateAreas(r));
        r.setWallCount(4); r.setHeight(null);
        assertThrows(InvalidTemplateApplicationException.class, () -> RoomEstimationService.calculateAreas(r));
    }
    @Test void rejectsInvalidOpeningsAndCombinedWidthWithoutClampingArea() {
        for (RoomOpening o : List.of(opening(0,"1","2"),opening(1,"-1","2"), opening(1,"5","2"),opening(1,"1","4"),opening(1,"4","3"))) {
            Room r=room(); r.getOpenings().add(o);
            assertThrows(InvalidTemplateApplicationException.class, () -> RoomEstimationService.calculateAreas(r));
        }
        Room r=room(); r.getOpenings().addAll(List.of(opening(1,"2.1","1"),opening(1,"2","1")));
        assertThrows(InvalidTemplateApplicationException.class, () -> RoomEstimationService.calculateAreas(r));
    }
    @Test void validatesRequiredHeightPrecisionAndNegativeQuantitiesAtApiBoundary() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator=factory.getValidator();
            var request=RoomRequestDto.builder().name("Room").width(d("4")).length(d("5")).build();
            assertTrue(validator.validate(request).stream().anyMatch(v -> v.getPropertyPath().toString().equals("height")));
            request.setHeight(d("3")); assertTrue(validator.validate(request).isEmpty());
            request.setWidth(d("0")); assertFalse(validator.validate(request).isEmpty());
            request.setWidth(d("4.001")); assertFalse(validator.validate(request).isEmpty());
            var material=ElementMaterialRequestDto.builder().requiredQuantity(d("-1")).wastePercentage(d("-1")).build();
            assertEquals(2,validator.validate(material).size());
        }
    }
}
