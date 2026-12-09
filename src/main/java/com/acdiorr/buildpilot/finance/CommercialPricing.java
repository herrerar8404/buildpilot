package com.acdiorr.buildpilot.finance;

import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.exception.QuotationValidationException;
import com.acdiorr.buildpilot.recipe.RecipeModels.Kind;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import static java.math.BigDecimal.ZERO;

/** Pure decimal pricing. The estimate keeps all quantities, regardless of who supplies them. */
public final class CommercialPricing {
    private static final BigDecimal LIMIT = new BigDecimal("999999999999.99");
    private CommercialPricing() {}

    public enum Mode { FIXED, PERCENT }
    public enum Supplier { CONTRACTOR, CLIENT }
    public enum Availability { UNKNOWN, NOT_ORDERED, ORDERED, ON_SITE, UNAVAILABLE }
    public record Adjustment(Mode mode, BigDecimal value) {}
    public record Tax(String name, BigDecimal rate) {}
    public record Supply(Supplier supplier, Availability availability) {}
    public record Settings(Adjustment indirect, Adjustment profit, Adjustment discount,
                           List<Tax> taxes, Map<String,Supply> supplies) {}
    public record Material(String key, long elementId, String location, String name, String unit,
                           BigDecimal quantity, BigDecimal estimate, Supplier supplier, Availability availability) {}
    public record Charge(Mode mode, BigDecimal entered, BigDecimal base, BigDecimal amount) {}
    public record TaxCharge(String name, BigDecimal rate, BigDecimal base, BigDecimal amount) {}
    public record Result(BigDecimal contractorMaterials, BigDecimal clientMaterialsReference,
                         BigDecimal labor, BigDecimal equipment, BigDecimal direct, Charge indirect,
                         BigDecimal subtotal, Charge profit, BigDecimal beforeDiscount, Charge discount,
                         BigDecimal taxBase, List<TaxCharge> taxes, BigDecimal total,
                         List<Material> materials, List<String> warnings) {}

    public static Settings legacy(BigDecimal indirect, BigDecimal profit) {
        return new Settings(new Adjustment(Mode.FIXED, indirect == null ? ZERO : indirect),
            new Adjustment(Mode.PERCENT, profit == null ? ZERO : profit), new Adjustment(Mode.FIXED,ZERO), List.of(), Map.of());
    }

    public static Settings validate(Settings s) {
        if(s==null || s.taxes()==null || s.supplies()==null || s.taxes().size()>30 || s.supplies().size()>10000)
            throw invalid("Configuración financiera incompleta o fuera de límites.");
        validateAdjustment(s.indirect(), false);
        validateAdjustment(s.profit(), false);
        validateAdjustment(s.discount(), true);
        Set<String> names=new HashSet<>();
        var taxes=new ArrayList<Tax>();
        for(Tax t:s.taxes()) {
            if(t==null || t.name()==null || t.name().isBlank() || t.name().trim().length()>100 ||
                !names.add(t.name().trim().toLowerCase(Locale.ROOT))) throw invalid("El nombre de cada impuesto debe ser único y no vacío.");
            amount(t.rate(),new BigDecimal("100"),"La tasa del impuesto");
            taxes.add(new Tax(t.name().trim(),t.rate()));
        }
        var supplies=new TreeMap<String,Supply>();
        for(var entry:s.supplies().entrySet()) {
            var v=entry.getValue();
            if(entry.getKey()==null || entry.getKey().isBlank() || entry.getKey().length()>512 ||
               v==null || v.supplier()==null || v.availability()==null) throw invalid("Asignación de suministro inválida.");
            if(v.supplier()!=Supplier.CONTRACTOR || v.availability()!=Availability.UNKNOWN) supplies.put(entry.getKey(), v);
        }
        return new Settings(s.indirect(),s.profit(),s.discount(),List.copyOf(taxes),Collections.unmodifiableMap(supplies));
    }
    private static void validateAdjustment(Adjustment a, boolean discount) {
        if(a==null || a.mode()==null) throw invalid("Define la modalidad financiera.");
        amount(a.value(),a.mode()==Mode.FIXED?LIMIT:(discount?new BigDecimal("100"):new BigDecimal("99999.99")), "El ajuste financiero");
    }
    public static BigDecimal amount(BigDecimal n, BigDecimal max, String label) {
        if(n==null || n.signum()<0 || n.stripTrailingZeros().scale()>2 || n.compareTo(max)>0)
            throw invalid(label+" debe ser no negativo, con hasta dos decimales y dentro del límite.");
        return money(n);
    }
    public static BigDecimal money(BigDecimal n) { return (n==null ? ZERO:n).setScale(2,RoundingMode.HALF_UP); }
    public static QuotationValidationException invalid(String message) { return new QuotationValidationException(message); }

    public static void present(com.acdiorr.buildpilot.dto.QuotationResponseDto q, Settings s, Result r) {
        q.setCommercialSettings(s);
        q.setCommercialPricing(r);
        q.setMaterialCost(r.contractorMaterials());
        q.setLaborCost(r.labor());
        q.setEquipmentCost(r.equipment());
        q.setIndirectCost(r.indirect().amount());
        q.setProfitMargin(s.profit().mode()==Mode.PERCENT ? s.profit().value() : ZERO);
        q.setSubtotal(r.subtotal());
        q.setProfitAmount(r.profit().amount());
        q.setTotalCost(r.total());
        if(q.getCoverage()!=null&&!r.warnings().isEmpty()){
            var pending=new ArrayList<>(q.getCoverage().pending());
            pending.addAll(r.warnings());
            q.setCoverage(new com.acdiorr.buildpilot.dto.QuotationCoverage.Summary(false,List.copyOf(pending),q.getCoverage().items()));
        }
    }
    private static Charge charge(Adjustment a, BigDecimal base) {
        return new Charge(a.mode(),a.value(),base,money(a.mode()==Mode.PERCENT?base.multiply(a.value()).movePointLeft(2):a.value()));
    }
    public static List<Material> supplies(Settings settings, List<QuotationRoomDto> rooms) {
        List<Material> out=new ArrayList<>();
        for(var room:rooms) for(var element:room.elements()) {
            long id=element.id();
            String location=room.levelName()+" / "+room.name()+" / "+element.name();
            for(var l:element.materials()) add(out,settings,"M:"+id+":"+l.materialId(),id,location,l.name(),l.unitMeasure(),l.finalQuantity(),l.calculatedCost());
            if(element.recipe()!=null){
                var snapshot=element.recipe().snapshot();
                for(var l:snapshot.report().lines()) if(l.kind()==Kind.MATERIAL) {
                    var work=snapshot.definition().works().stream().filter(w->w.key().equals(l.workKey())).findFirst().orElseThrow();
                    var resource=work.resources().stream().filter(x->x.key().equals(l.resourceKey())).findFirst().orElseThrow();
                    String key="R:"+id+":"+element.recipe().recipeId()+":"+resource.catalogId()+":"+
                        encode(l.workKey())+":"+encode(l.resourceKey());
                    add(out,settings,key,id,location,l.name(),l.unit(),l.quantity(),l.cost());
                }
            }
        }
        return List.copyOf(out);
    }
    private static String encode(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private static void add(List<Material> out,Settings s,String key,long id,String location,String name,String unit,BigDecimal qty,BigDecimal estimate) {
        var supply=s.supplies().getOrDefault(key,new Supply(Supplier.CONTRACTOR,Availability.UNKNOWN));
        out.add(new Material(key,id,location,name,unit,qty,estimate,supply.supplier(),supply.availability()));
    }

    public static Result calculate(Settings settings,List<QuotationRoomDto> rooms,BigDecimal labor,BigDecimal equipment) {
        var materials=supplies(settings,rooms);
        BigDecimal customer=ZERO, contractor=ZERO;
        for(var line:materials) {
            if(line.estimate()==null) continue;
            if(line.supplier()==Supplier.CLIENT) customer=customer.add(line.estimate());
            else contractor=contractor.add(line.estimate());
        }
        labor=money(labor);equipment=money(equipment);contractor=money(contractor);
        BigDecimal direct=contractor.add(labor).add(equipment);
        Charge indirect=charge(settings.indirect(),direct);
        BigDecimal subtotal=direct.add(indirect.amount());
        Charge profit=charge(settings.profit(),subtotal);
        BigDecimal beforeDiscount=subtotal.add(profit.amount());
        Charge discount=charge(settings.discount(),beforeDiscount);
        if(discount.amount().compareTo(beforeDiscount)>0) throw invalid("El descuento excede el precio antes de descuento.");
        BigDecimal taxBase=beforeDiscount.subtract(discount.amount());
        var taxes=settings.taxes().stream().map(t->new TaxCharge(t.name(),t.rate(),taxBase,money(taxBase.multiply(t.rate()).movePointLeft(2)))).toList();
        BigDecimal total=taxes.stream().map(TaxCharge::amount).reduce(taxBase,BigDecimal::add);
        if(beforeDiscount.compareTo(LIMIT)>0 || total.compareTo(LIMIT)>0) throw invalid("El total de la cotización excede el límite monetario permitido.");
        var warnings=materials.stream().filter(m->m.availability()==Availability.UNAVAILABLE).map(m->"Suministro no disponible: "+m.name()+" ("+m.location()+").").toList();
        return new Result(contractor,money(customer),labor,equipment,direct,indirect,subtotal,profit,beforeDiscount,discount,taxBase,taxes,total,materials,warnings);
    }
}
