package com.acdiorr.buildpilot.stair;

import static com.acdiorr.buildpilot.stair.StairGeometry.*;
import static org.assertj.core.api.Assertions.*;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class StairGeometryTest {
    @Test
    void modelsLAndUWithoutChargingTheArrivalAsATread() {
        Flight first=new Flight(n("1"),n("2"),Direction.EAST,8,n("0.28"),true);
        var l=build(n("0"),n("2.8"),n("1"),n("0.175"),List.of(first,
            new Flight(n("3.46"),n("2.5"),Direction.SOUTH,8,n("0.28"),true)),
            List.of(new Landing(n("2.96"),n("1.5"),n("1"),n("1"),null)));
        assertThat(l.risers()).isEqualTo(16);
        assertThat(l.treadCount()).isEqualTo(14);
        assertThat(l.landings().get(0).elevation()).isEqualByComparingTo("1.4");
        var u=build(n("0"),n("2.8"),n("1"),null,List.of(first,
            new Flight(n("2.96"),n("3"),Direction.WEST,8,n("0.28"),true)),
            List.of(new Landing(n("2.96"),n("1.5"),n("1"),n("2"),null)));
        assertThat(u.riserHeight()).isEqualByComparingTo("0.175");
        assertThat(u.flights().get(1).inclinedLength()).isGreaterThan(n("1.96"));
    }

    @Test
    void rejectsDisconnectedLandingsAndIncompatibleRiserHeight() {
        Flight first=new Flight(n("1"),n("2"),Direction.EAST,8,n("0.28"),true);
        Flight detached=new Flight(n("5"),n("2"),Direction.EAST,8,n("0.28"),true);
        assertThatThrownBy(()->build(n("0"),n("2.8"),n("1"),null,List.of(first,detached),
            List.of(new Landing(n("2.96"),n("1.5"),n("1"),n("1"),null))))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("descanso");
        assertThatThrownBy(()->build(n("0"),n("2.8"),n("1"),n("0.18"),List.of(first,detached),
            List.of(new Landing(n("2.96"),n("1.5"),n("1"),n("1"),null))))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("contrahuella");
    }

    private BigDecimal n(String value) { return new BigDecimal(value); }
}
