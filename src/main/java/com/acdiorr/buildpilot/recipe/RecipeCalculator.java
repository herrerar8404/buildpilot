package com.acdiorr.buildpilot.recipe;

import static com.acdiorr.buildpilot.recipe.RecipeModels.*;
import com.acdiorr.buildpilot.exception.QuotationValidationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** No universal construction consumptions: all coefficients come from the saved recipe. */
public final class RecipeCalculator {
    private RecipeCalculator() {}
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    public static Report calculate(Definition definition, List<Basis> bases) {
        var lines = new ArrayList<Line>();
        var pending = new ArrayList<String>();
        var totals = new EnumMap<Kind,BigDecimal>(Kind.class);
        for (Kind k : Kind.values()) totals.put(k,ZERO);
        for (Work w : definition.works()) {
            Basis b = bases.stream().filter(x->x.workKey().equals(w.key())).findFirst().orElseThrow();
            if (b.quantity()==null || b.quantity().signum()<=0) pending.add(w.name()+": falta cantidad de "+b.origin());
            for (Resource r : w.resources()) {
                BigDecimal q = null, cost = null;
                if (b.quantity()!=null && b.quantity().signum()>0) {
                    q = r.mode()==Mode.TIME ? b.quantity().divide(r.consumption(),12,RoundingMode.HALF_UP)
                            : b.quantity().multiply(r.consumption());
                    if (r.mode()==Mode.TIME && !r.unit().equals(r.productivityUnit().name())) {
                        q = r.productivityUnit()==TimeUnit.DAY ? q.multiply(r.hoursPerDay())
                                : q.divide(r.hoursPerDay(),12,RoundingMode.HALF_UP);
                    }
                    if (r.kind()==Kind.MATERIAL) q=q.multiply(BigDecimal.ONE.add(waste(r).movePointLeft(2)));
                    q=q.setScale(4,RoundingMode.HALF_UP);
                    cost=q.multiply(r.price()).setScale(2,RoundingMode.HALF_UP);
                    if (cost.compareTo(new BigDecimal("999999999999.99"))>0) throw invalid("El costo de "+r.name()+" excede el límite monetario.");
                    totals.put(r.kind(),totals.get(r.kind()).add(cost));
                }
                lines.add(new Line(w.key(),r.key(),w.name(),r.name(),r.kind(),b.quantity(),w.unit(),q,r.unit(),r.price(),
                        waste(r),cost,b.origin()+"; "+r.priceOrigin()+"; "+(r.mode()==Mode.TIME ? "rendimiento "+r.consumption()+" "+w.unit()+"/"+r.productivityUnit()
                        +(r.hoursPerDay()==null?"":"; jornada="+r.hoursPerDay()+" horas") : "consumo "+r.consumption()+" "+r.unit()+"/"+w.unit())));
            }
        }
        BigDecimal total=totals.values().stream().reduce(ZERO,BigDecimal::add);
        if(total.compareTo(new BigDecimal("999999999999.99"))>0) throw invalid("El total de la receta excede el límite monetario.");
        return new Report(List.copyOf(lines),List.copyOf(bases),List.copyOf(pending),totals.get(Kind.MATERIAL),totals.get(Kind.LABOR),totals.get(Kind.EQUIPMENT),total);
    }
    public static BigDecimal waste(Resource r) { return r.waste()==null?BigDecimal.ZERO:r.waste(); }
    public static QuotationValidationException invalid(String message) { return new QuotationValidationException(message); }
}
