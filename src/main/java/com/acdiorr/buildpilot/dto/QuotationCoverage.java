package com.acdiorr.buildpilot.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public final class QuotationCoverage {
    private QuotationCoverage() {}
    public enum Disposition { INCLUDED, EXCLUDED, NOT_APPLICABLE }
    public enum Status { UNDEFINED, PENDING, QUOTED, EXCLUDED, NOT_APPLICABLE }

    public record Scope(@Size(max = 2000) String description,
                        @Size(max = 500) List<@NotNull @Valid Entry> entries) {
        public Scope { entries = entries == null ? List.of() : List.copyOf(entries); }
    }

    public record Entry(@NotNull @Positive Long elementId, @NotNull Disposition disposition,
                        @Size(max = 500) String reason,
                        @DecimalMin("0") @Digits(integer = 12, fraction = 4) BigDecimal basisQuantity,
                        Boolean materialsRequired, @Valid Resource labor, @Valid Resource equipment) {}

    // Null applicability is unknown; false is an explicit declaration, not a default.
    public record Resource(Boolean required, @DecimalMin("0") @Digits(integer = 8, fraction = 4) BigDecimal quantity,
                           @Size(max = 35) String unit, @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice) {}
    public record Item(Long elementId, String location, String work, Status status,
                       List<String> pending, String reason) {}
    public record Summary(boolean complete, List<String> pending, List<Item> items) {}
    public record Evaluation(Summary summary, List<QuotationRoomDto> pricedRooms, BigDecimal materialCost,
                             BigDecimal laborCost, BigDecimal equipmentCost) {}
}
