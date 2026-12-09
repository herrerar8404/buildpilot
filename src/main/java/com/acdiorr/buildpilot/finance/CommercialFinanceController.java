package com.acdiorr.buildpilot.finance;

import com.acdiorr.buildpilot.dto.QuotationResponseDto;
import com.acdiorr.buildpilot.history.QuotationHistoryService;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.repository.QuotationRepository;
import com.acdiorr.buildpilot.service.QuotationService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static com.acdiorr.buildpilot.finance.CommercialPricing.*;

@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/projects/{projectId}")
@Transactional
public class CommercialFinanceController {
    private final ProjectRepository projects;
    private final QuotationRepository quotations;
    private final QuotationService quotes;
    private final QuotationHistoryService history;
    private final JdbcTemplate sql;
    private final ObjectMapper json;

    public record Finance(Settings settings, Result pricing) {}
    public record FinancePreview(String token, Result previous, Result proposed) {}
    public record FinanceConfirmation(Settings settings, String token) {}
    public enum PaymentKind { ADVANCE, PAYMENT, VOID }
    private final com.acdiorr.buildpilot.access.Collaboration collaboration;
    public record PaymentInput(PaymentKind kind, LocalDate date, BigDecimal amount, String method, String reference) {}
    public record VoidInput(String reason) {}
    public record Correction(PaymentInput replacement,String reason) {}
    public record Event(long id, PaymentKind kind, LocalDate date, BigDecimal amount, String method, String reference,
                        String reason, Long voidsId, String recordedAt) {}
    public record Ledger(long version, BigDecimal quoted, BigDecimal collected, BigDecimal remaining,List<Event> events) {}

    private void lock(long id){projects.findLockedById(id).orElseThrow(()->invalid("Proyecto inexistente."));}
    private Finance finance(QuotationResponseDto q){
        var settings=q.getCommercialSettings()==null?legacy(q.getIndirectCost(),q.getProfitMargin()):q.getCommercialSettings();
        return new Finance(settings,calculate(settings,q.getRooms(),q.getLaborCost(),q.getEquipmentCost()));
    }
    private String token(Object object){
        try{
            var hash=java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(hash.digest(json.writeValueAsBytes(object)));
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    @GetMapping("/commercial-finance") public Finance read(@PathVariable long projectId){
        lock(projectId);
        return finance(quotes.getByProject(projectId));
    }
    private FinancePreview preview(long id, Settings proposed){
        var q=quotes.getByProject(id);
        var previous=finance(q);
        var normalized=validate(proposed);
        var known=supplies(normalized,q.getCoverageInventory()).stream().map(Material::key).collect(java.util.stream.Collectors.toSet());
        for(String key:normalized.supplies().keySet()) if(!known.contains(key)&&!previous.settings().supplies().containsKey(key))
            throw invalid("El material ya no pertenece al presupuesto: "+key);
        var result=calculate(normalized,q.getRooms(),q.getLaborCost(),q.getEquipmentCost());
        return new FinancePreview(token(List.of(id,previous.settings(),previous.pricing(),
                supplies(previous.settings(),q.getCoverageInventory()),normalized,result)),previous.pricing(),result);
    }
    @PostMapping("/commercial-finance/preview") public FinancePreview previewFinance(@PathVariable long projectId,@RequestBody Settings settings){
        lock(projectId);return preview(projectId,settings);
    }
    @PutMapping("/commercial-finance") public Finance confirm(@PathVariable long projectId,@RequestBody FinanceConfirmation r){
        lock(projectId);
        var settings=validate(r.settings());
        var p=preview(projectId,settings);
        if(!p.token().equals(r.token()))throw invalid("El presupuesto cambió. Vuelve a previsualizar el efecto antes de guardar.");
        var q=quotations.findLockedByProjectId(projectId).orElseThrow(()->invalid("No hay cotización."));
        q.setCommercialSettings(settings);quotations.saveAndFlush(q);
        return finance(quotes.getByProject(projectId));
    }

    private List<Event> events(long id) {
        return sql.query("select * from quotation_payment_events where version_id=? order by id",(r,n)->
            new Event(r.getLong("id"),PaymentKind.valueOf(r.getString("kind")),r.getObject("payment_date",LocalDate.class),
                r.getBigDecimal("amount"),r.getString("method"),r.getString("reference"),r.getString("reason"),
                r.getObject("voids_id",Long.class),r.getTimestamp("created_at").toInstant().toString()),id);
    }
    private Ledger ledger(QuotationHistoryService.Version v) {
        var events=events(v.id());var voided=new HashSet<Long>();
        events.stream().filter(x->x.kind()==PaymentKind.VOID).forEach(x->voided.add(x.voidsId()));
        var collected=events.stream().filter(x->x.kind()!=PaymentKind.VOID&&!voided.contains(x.id()))
                .map(Event::amount).reduce(money(null),BigDecimal::add);
        var quoted=v.snapshot().quotation().getTotalCost();
        return new Ledger(v.number(),quoted,collected,quoted.subtract(collected),events);
    }
    private PaymentInput valid(PaymentInput r){
        if(r==null || r.kind()==null || r.kind()==PaymentKind.VOID || r.date()==null || r.date().getYear()<1 || r.date().getYear()>9999)
            throw invalid("Define anticipo o pago y una fecha válida.");
        var a=amount(r.amount(),new BigDecimal("999999999999.99"),"El pago");
        if(a.signum()==0)throw invalid("El pago debe ser mayor a cero.");
        return new PaymentInput(r.kind(),r.date(),a,required(r.method(),60,"método"),required(r.reference(),150,"referencia"));
    }
    private String required(String text,int length,String field){
        if(text==null||text.isBlank()||text.trim().length()>length)throw invalid("Indica "+field+" (máximo "+length+" caracteres).");
        return text.trim();
    }
    private void insert(long version,PaymentInput input,BigDecimal available){
        if(input.amount().compareTo(available)>0)throw invalid("El pago excede el saldo. No se registran sobrepagos sin definir su política.");
        sql.update("insert into quotation_payment_events(version_id,kind,payment_date,amount,method,reference) values(?,?,?,?,?,?)",
            version,input.kind().name(),input.date(),input.amount(),input.method(),input.reference());
    }
    private Event target(Ledger ledger,long eventId) {
        if(ledger.events().stream().anyMatch(e->Objects.equals(e.voidsId(),eventId)))throw invalid("El pago ya fue anulado.");
        return ledger.events().stream().filter(e->e.id()==eventId&&e.kind()!=PaymentKind.VOID).findFirst()
            .orElseThrow(()->invalid("El pago no pertenece a esta versión."));
    }
    private void putVoid(long version,Event event,String reason){
        sql.update("insert into quotation_payment_events(version_id,kind,payment_date,amount,reason,voids_id) values(?,'VOID',?,0,?,?)",
            version,LocalDate.now(java.time.ZoneId.of("America/Mexico_City")),required(reason,500,"motivo"),event.id());
    }
    @GetMapping("/quotation-versions/{number}/payments") @Transactional(readOnly=true)
    public Ledger payments(@PathVariable long projectId,@PathVariable long number){return ledger(history.get(projectId,number));}
    @PostMapping("/quotation-versions/{number}/payments")
    public Ledger payment(@PathVariable long projectId,@PathVariable long number,@RequestBody PaymentInput r){
        lock(projectId);var version=history.get(projectId,number);insert(version.id(),valid(r),ledger(version).remaining());
        collaboration.auditCurrent(projectId, "RECORD_PAYMENT", "v" + number); return ledger(version);
    }
    @PostMapping("/quotation-versions/{number}/payments/{eventId}/void")
    public Ledger voidPayment(@PathVariable long projectId,@PathVariable long number,@PathVariable long eventId,@RequestBody VoidInput r){
        lock(projectId);var version=history.get(projectId,number);putVoid(version.id(),target(ledger(version),eventId),r.reason());
        collaboration.auditCurrent(projectId, "VOID_PAYMENT", "v" + number + "/payment/" + eventId); return ledger(version);
    }
    @PostMapping("/quotation-versions/{number}/payments/{eventId}/correct")
    public Ledger correct(@PathVariable long projectId,@PathVariable long number,@PathVariable long eventId,@RequestBody Correction r){
        lock(projectId);var version=history.get(projectId,number);var ledger=ledger(version);
        var old=target(ledger,eventId);var corrected=valid(r.replacement());putVoid(version.id(),old,r.reason());
        insert(version.id(),corrected,ledger.remaining().add(old.amount()));
        collaboration.auditCurrent(projectId, "CORRECT_PAYMENT", "v" + number + "/payment/" + eventId); return ledger(version);
    }
}
