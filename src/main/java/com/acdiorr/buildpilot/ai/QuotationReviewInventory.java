package com.acdiorr.buildpilot.ai;

import com.acdiorr.buildpilot.dto.QuotationCoverage.*;
import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.entity.Quotation;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.repository.QuotationRepository;
import com.acdiorr.buildpilot.service.QuotationCoverageEvaluator;
import com.acdiorr.buildpilot.service.QuotationDetailService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class QuotationReviewInventory {
    record Part(long elementId, String name, String level, String space, String type,
                BigDecimal quantity, String unit, BigDecimal materialCost, Status status,
                List<String> pending, List<String> pendingIfIncluded, String recipe, List<String> recipeWorks) {}

    record Inventory(List<Part> parts, List<String> pending) {}

    private final ProjectRepository projects;
    private final QuotationRepository quotations;
    private final QuotationDetailService details;

    @Transactional(readOnly = true)
    public Inventory read(Long projectId) {
        if (!projects.existsById(projectId)) throw new ProjectNotFoundException(projectId);
        var current = quotations.findByProjectId(projectId).map(Quotation::getCoverageScope).orElse(null);
        var rooms = details.getRooms(projectId);
        return collect(rooms, current);
    }

    static Inventory collect(List<QuotationRoomDto> rooms, Scope current) {
        var saved = new HashMap<Long, Entry>();
        if (current != null) current.entries().forEach(entry -> saved.put(entry.elementId(), entry));
        var summary = QuotationCoverageEvaluator.evaluate(current, rooms).summary();
        var proposed = rooms.stream().flatMap(room -> room.elements().stream()).map(element -> {
            var entry = saved.get(element.id());
            return entry == null
                ? new Entry(element.id(), Disposition.INCLUDED, null, null, null, null, null)
                : new Entry(element.id(), Disposition.INCLUDED, entry.reason(), entry.basisQuantity(),
                    entry.materialsRequired(), entry.labor(), entry.equipment());
        }).toList();
        var actual = items(summary);
        var hypothetical = items(QuotationCoverageEvaluator.evaluate(new Scope(null, proposed), rooms).summary());

        var parts = new ArrayList<Part>();
        for (var room : rooms) for (var element : room.elements()) {
            var item = actual.get(element.id());
            var recipe = element.recipe() == null ? null : element.recipe().snapshot().definition();
            parts.add(new Part(element.id(), element.name(), room.levelName(), room.name(), element.elementType(),
                element.quantity(), element.unitMeasure(), element.materialCost(), item.status(), item.pending(),
                hypothetical.get(element.id()).pending(), recipe == null ? null : recipe.name(),
                recipe == null ? List.of() : recipe.works().stream().map(work -> work.name()).toList()));
        }
        return new Inventory(List.copyOf(parts), summary.pending());
    }

    private static Map<Long, Item> items(Summary summary) {
        var result = new HashMap<Long, Item>();
        summary.items().forEach(item -> result.put(item.elementId(), item));
        return result;
    }
}
