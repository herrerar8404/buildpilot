package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.dto.QuotationCoverage.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

public final class QuotationCoverageEvaluator {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private QuotationCoverageEvaluator() {}

    public static Evaluation evaluate(Scope scope, List<QuotationRoomDto> rooms) {
        var entries = new HashMap<Long, Entry>();
        var pending = new ArrayList<String>();
        if (scope == null || blank(scope.description())) pending.add("Falta definir el alcance de la cotización.");
        if (scope != null) for (Entry entry : scope.entries()) entries.put(entry.elementId(), entry);
        var seen = new HashSet<Long>();
        var items = new ArrayList<Item>();
        var pricedRooms = new ArrayList<QuotationRoomDto>();
        BigDecimal material = ZERO, labor = ZERO, equipment = ZERO;
        boolean included = false;

        for (var room : rooms) {
            var pricedElements = new ArrayList<QuotationRoomDto.Element>();
            BigDecimal roomCost = ZERO;
            for (var element : room.elements()) {
                seen.add(element.id());
                Entry e = entries.get(element.id());
                var issues = new ArrayList<String>();
                Status status;
                if (e == null) {
                    status = Status.UNDEFINED;
                    issues.add("Define si el trabajo está incluido, excluido o no aplica.");
                } else if (e.disposition() != Disposition.INCLUDED) {
                    status = e.disposition() == Disposition.EXCLUDED ? Status.EXCLUDED : Status.NOT_APPLICABLE;
                    if (blank(e.reason())) issues.add("Falta el motivo de esta clasificación.");
                } else {
                    included = true;
                    if (!positive(element.quantity())) issues.add("Falta una cantidad válida del elemento.");
                    if (element.quantity() != null && (e.basisQuantity() == null
                            || element.quantity().compareTo(e.basisQuantity()) != 0))
                        issues.add("Confirma las cantidades y tarifas con la medida actual.");
                    if(element.recipe()!=null) {
                        var app=element.recipe();
                        issues.addAll(app.pending());
                        labor=labor.add(app.snapshot().report().labor());
                        equipment=equipment.add(app.snapshot().report().equipment());
                        // Recipe resources already declare their applicability. Extra concepts remain explicit.
                        if(e.labor()!=null && Boolean.TRUE.equals(e.labor().required()))
                            labor=labor.add(resource(e.labor(), "mano de obra adicional", issues));
                        if(e.equipment()!=null && Boolean.TRUE.equals(e.equipment().required()))
                            equipment=equipment.add(resource(e.equipment(), "equipo adicional", issues));
                    } else {
                        if (Set.of("DECORATIVE_TRIM","SIDEWALK_LAYER","CURB","STAIR_COMPONENT").contains(element.elementType())) issues.add("Aplica una receta a esta partida para presupuestar sus recursos.");
                        if (e.materialsRequired() == null) issues.add("Define si requiere materiales.");
                        if (Boolean.TRUE.equals(e.materialsRequired()) && element.materials().isEmpty())
                            issues.add("Faltan materiales asignados.");
                        if (Boolean.FALSE.equals(e.materialsRequired()) && !element.materials().isEmpty())
                            issues.add("Hay materiales asignados; revísalos o declara que se requieren.");
                        if (Boolean.TRUE.equals(e.materialsRequired())) for (var line : element.materials()) {
                            if (!positive(line.finalQuantity())) issues.add("Falta cantidad válida para " + line.name() + ".");
                            if("AUTO".equals(line.quantityMode()) && line.basisArea()!=null && element.quantity()!=null && line.basisArea().compareTo(element.quantity())!=0)
                            issues.add("Reestima "+line.name()+": su cantidad automática proviene de un área anterior.");
                        if (line.calculatedCost() == null) issues.add("Falta precio estimado de " + line.name() + ".");
                        }
                        labor = labor.add(resource(e.labor(), "mano de obra", issues));
                        equipment = equipment.add(resource(e.equipment(), "equipo", issues));
                    }
                    status = issues.isEmpty() ? Status.QUOTED : Status.PENDING;
                }
                // Legacy estimates keep their amounts. Scoped estimates only charge explicitly included work.
                if (scope == null || (e != null && e.disposition() == Disposition.INCLUDED)) {
                    pricedElements.add(element);
                    roomCost = roomCost.add(element.materialCost());
                }
                items.add(new Item(element.id(), room.levelName() + " / " + room.name(), element.name(),
                        status, List.copyOf(issues), e == null ? null : e.reason()));
            }
            pricedRooms.add(new QuotationRoomDto(room.id(), room.name(), room.levelId(), room.levelName(), roomCost, pricedElements));
            material = material.add(roomCost);
        }
        for (Long id : entries.keySet().stream().sorted().toList())
            if (!seen.contains(id)) pending.add("El elemento #" + id + " ya no existe; elimina su clasificación o revisa el alcance.");
        if (!included) pending.add("No hay trabajos incluidos explícitamente.");
        boolean complete = pending.isEmpty() && items.stream().allMatch(i -> i.pending().isEmpty());
        return new Evaluation(new Summary(complete, List.copyOf(pending), List.copyOf(items)),
                List.copyOf(pricedRooms), material, labor, equipment);
    }

    private static BigDecimal resource(Resource r, String name, List<String> issues) {
        if (r == null || r.required() == null) {
            issues.add("Define si requiere " + name + ".");
            return ZERO;
        }
        if (!r.required()) return ZERO;
        if (!positive(r.quantity())) issues.add("Falta la cantidad de " + name + ".");
        if (blank(r.unit())) issues.add("Falta la unidad de " + name + ".");
        if (r.unitPrice() == null || r.unitPrice().signum() < 0) issues.add("Falta la tarifa de " + name + ".");
        return positive(r.quantity()) && !blank(r.unit()) && r.unitPrice() != null && r.unitPrice().signum() >= 0
                ? r.quantity().multiply(r.unitPrice()).setScale(2, RoundingMode.HALF_UP) : ZERO;
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static boolean positive(BigDecimal n) { return n != null && n.signum() > 0; }
}
