package com.acdiorr.buildpilot.service.impl;

import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.dto.QuotationResponseDto;
import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.service.QuotationPdfService;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.UnitValue;
import com.itextpdf.layout.properties.TextAlignment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@Service
@RequiredArgsConstructor
public class QuotationPdfServiceImpl implements QuotationPdfService {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final ProjectRepository projectRepository;
    private final com.acdiorr.buildpilot.service.QuotationService quotationService;

    @Override
    @Transactional
    public byte[] generateQuotationPdf(Long projectId) {
        log.info("Generating quotation PDF for project id: {}", projectId);

        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        QuotationResponseDto quotation = quotationService.getByProject(projectId);

        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            PdfWriter writer = new PdfWriter(outputStream);
            PdfDocument pdf = new PdfDocument(writer);
            Document document = new Document(pdf);

            document.setMargins(36, 36, 36, 36);
            addHeader(document);
            addProjectSection(document, project);
            addCoverage(document, quotation);
            addFinancialSection(document, quotation);
            addStructuralEstimate(document, quotation);
            if(quotation.getCommercialPricing()==null) addBreakdown(document, quotation);
            else {
                addSupplyBreakdown(document, quotation.getCommercialPricing());
                addContractorWork(document, quotation);
            }

            document.close();
            return outputStream.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate quotation PDF", ex);
        }
    }

    private void addStructuralEstimate(Document document, QuotationResponseDto quote) {
        var attached = quote.getStructuralEstimate();
        if (attached == null) return;
        var estimate = attached.estimate();
        document.add(new Paragraph("Presupuesto estructural preliminar #" + estimate.id()).setBold());
        document.add(new Paragraph(estimate.snapshot().notice()));
        document.add(new Paragraph("Alternativa #" + estimate.selectionId() + " · Captura v" + estimate.revisionNumber()));
        var lines = estimate.snapshot().lines();
        for (int index = 0; index < lines.size(); index++) {
            var line = lines.get(index);
            var amount = line.subtotal() == null ? "tarifa pendiente" : line.subtotal().toPlainString() + " MXN";
            var source = line.rate() == null ? "" : " · " + line.rate().source();
            document.add(new Paragraph(line.label() + " · " + line.quantity().toPlainString() + " "
                    + line.unit() + " · " + amount + source
                    + (attached.excludedLines().contains(index) ? " · Ya contemplada en la cotización; no se suma." : "")));
        }
        if (!attached.excludedBeamAllocations().isEmpty()) {
            document.add(new Paragraph("Conciliación parcial de trabes por espacio").setBold());
            var allocations = estimate.snapshot().beamAllocations();
            for (int index = 0; index < allocations.size(); index++) {
                var allocation = allocations.get(index);
                document.add(new Paragraph(allocation.location() + " · " + allocation.amount().setScale(2).toPlainString() + " MXN"
                        + (attached.excludedBeamAllocations().contains(index)
                                ? " · Ya contemplada en la cotización; no se suma."
                                : " · Se considera para planeación.")).setFontSize(10));
            }
        }
        for (String item : estimate.snapshot().pending()) document.add(new Paragraph(item).setFontSize(10));
        String status = switch (attached.status()) {
            case INCLUDED -> "Total preliminar de planeación (cotización comercial + partidas estructurales con tarifa): "
                    + attached.planningTotal().toPlainString() + " MXN";
            case COMMERCIAL_ONLY -> "Las partidas del anteproyecto ya están contempladas; no hay un importe adicional.";
            case NO_RATES -> "Pendiente de tarifas estructurales.";
            case REVIEW_SCOPE -> "Pendiente de confirmar el alcance para sumar el presupuesto.";
            case STALE_PLAN -> "Plano desactualizado. Presupuesto histórico.";
        };
        document.add(new Paragraph(status).setBold());
    }

    private void addHeader(Document document) {
        Paragraph title = new Paragraph("BuildPilot Construction Quotation")
                .setBold()
                .setFontSize(18)
                .setTextAlignment(TextAlignment.CENTER)
                .setFontColor(new DeviceRgb(33, 37, 41));

        Paragraph generatedAt = new Paragraph("Generated at: " + DATE_TIME_FORMATTER.format(LocalDateTime.now()))
                .setFontSize(10)
                .setTextAlignment(TextAlignment.CENTER)
                .setFontColor(new DeviceRgb(108, 117, 125))
                .setMarginBottom(20);

        document.add(title);
        document.add(generatedAt);
    }

    private void addProjectSection(Document document, Project project) {
        Paragraph sectionTitle = new Paragraph("Project Information")
                .setBold()
                .setFontSize(13)
                .setMarginBottom(8)
                .setFontColor(new DeviceRgb(33, 37, 41));

        Table table = new Table(new float[]{180f, 330f});
        table.setWidth(UnitValue.createPercentValue(100));

        addInfoRow(table, "Project Name", project.getProjectName());
        addInfoRow(table, "Client", project.getClientName());
        addInfoRow(table, "Construction Type", project.getConstructionType());
        addInfoRow(table, "Address", project.getAddress());
        addInfoRow(table, "Description", project.getDescription());
        addInfoRow(table, "Creation Date", project.getCreationDate() != null
                ? DATE_FORMATTER.format(project.getCreationDate())
                : "-");

        table.setMarginBottom(18);
        document.add(sectionTitle);
        document.add(table);
    }

    private void addFinancialSection(Document document, QuotationResponseDto quotation) {
        Paragraph sectionTitle = new Paragraph("Financial Summary")
                .setBold()
                .setFontSize(13)
                .setMarginBottom(8)
                .setFontColor(new DeviceRgb(33, 37, 41));

        Table table = new Table(new float[]{220f, 140f});
        table.setWidth(UnitValue.createPercentValue(70));

        var pricing=quotation.getCommercialPricing();
        if(pricing==null){
            addMoneyRow(table, "Material Cost", quotation.getMaterialCost());
            addMoneyRow(table, "Labor Cost", quotation.getLaborCost());
            if (quotation.getCoverageScope() != null) addMoneyRow(table, "Equipo", quotation.getEquipmentCost());
            addMoneyRow(table, "Indirect Cost", quotation.getIndirectCost());
            addPercentRow(table, "Profit Margin", quotation.getProfitMargin());
            addMoneyRow(table, "Subtotal", quotation.getSubtotal());
            addMoneyRow(table, "Profit Amount", quotation.getProfitAmount());

        }else{
            addMoneyRow(table,"Materiales del contratista",pricing.contractorMaterials());
            addMoneyRow(table,"Mano de obra",pricing.labor());
            addMoneyRow(table,"Equipo y conceptos explícitos",pricing.equipment());
            addMoneyRow(table,"Costo directo a cobrar",pricing.direct());
            addCharge(table,"Indirectos",pricing.indirect());
            addMoneyRow(table,"Subtotal de costo",pricing.subtotal());
            addCharge(table,"Utilidad",pricing.profit());
            addMoneyRow(table,"Precio antes de descuento",pricing.beforeDiscount());
            addCharge(table,"Descuento",pricing.discount());
            addMoneyRow(table,"Base después de descuento",pricing.taxBase());
            for(var tax:pricing.taxes())addMoneyRow(table,tax.name()+" ("+number(tax.rate())+" % sobre "+formatMoney(tax.base())+")",tax.amount());
            addMoneyRow(table,"Materiales del cliente (referencia, no cobrados)",pricing.clientMaterialsReference());
        }
        Cell labelCell = createCell(pricing==null?"Total Cost":"Total a pagar al contratista", true);
        Cell valueCell = createCell(formatMoney(quotation.getTotalCost()), true);
        table.addCell(labelCell);
        table.addCell(valueCell);

        table.setMarginBottom(8);
        document.add(sectionTitle);
        document.add(table);

        if (quotation.getNotes() != null && !quotation.getNotes().isBlank()) {
            Paragraph notes = new Paragraph("Notes: " + quotation.getNotes())
                    .setFontSize(10)
                    .setFontColor(new DeviceRgb(73, 80, 87));
            document.add(notes);
        }
    }

    private void addCoverage(Document document, QuotationResponseDto quotation) {
        var coverage = quotation.getCoverage();
        if (coverage == null) return;
        document.add(new Paragraph(coverage.complete() ? "COMPLETA DENTRO DEL ALCANCE" : "COTIZACIÓN PRELIMINAR")
                .setBold().setFontSize(14));
        var scope = quotation.getCoverageScope();
        document.add(new Paragraph("Alcance: " + (scope == null || scope.description() == null || scope.description().isBlank()
                ? "sin definir" : scope.description())).setFontSize(10));
        document.add(new Paragraph("Este documento no acredita revisión estructural ni cobertura de toda la obra.").setFontSize(9));
        coverage.pending().forEach(problem -> document.add(new Paragraph("Pendiente: " + problem).setFontSize(9)));
        for (var item : coverage.items()) {
            if (item.status() == com.acdiorr.buildpilot.dto.QuotationCoverage.Status.QUOTED) continue;
            String label = switch (item.status()) {
                case UNDEFINED -> "Pendiente de definir";
                case PENDING -> "Pendiente de presupuestar";
                case EXCLUDED -> "Excluido";
                case NOT_APPLICABLE -> "No aplica";
                case QUOTED -> "Presupuestado";
            };
            String line = item.location() + " / " + item.work() + " — " + label;
            if (item.reason() != null && !item.reason().isBlank()) line += ": " + item.reason();
            document.add(new Paragraph(line).setFontSize(9).setKeepWithNext(!item.pending().isEmpty()));
            for (String problem : item.pending()) document.add(new Paragraph("• " + problem).setFontSize(9));
        }
    }

    private void addBreakdown(Document document, QuotationResponseDto quotation) {
        document.add(new Paragraph("Material Breakdown").setBold().setFontSize(13));
        document.add(new Paragraph("Persisted estimates. Catalog price changes require re-estimation. " +
                "Empty surfaces are not included in material costs.").setFontSize(9));
        if (quotation.getRooms().isEmpty()) {
            document.add(new Paragraph("No rooms registered."));
        }
        for (QuotationRoomDto room : quotation.getRooms()) {
            document.add(new Paragraph(room.levelName() + " / " + room.name() + " - Materials: " + formatMoney(room.materialCost()))
                    .setBold().setKeepWithNext(true));
            if (room.elements().isEmpty()) document.add(new Paragraph("No construction elements."));
            for (QuotationRoomDto.Element element : room.elements()) {
                document.add(new Paragraph(element.name() + " | " + element.elementType() + " | " +
                        (element.quantity() == null ? "-" : element.quantity().toPlainString()) + " " +
                        (element.unitMeasure() == null ? "" : element.unitMeasure()) +
                        " | " + formatMoney(element.materialCost())).setFontSize(10).setKeepWithNext(true));
                if(element.recipe()!=null) {
                    var app=element.recipe(); var report=app.snapshot().report();
                    document.add(new Paragraph("Receta: "+app.snapshot().definition().name()+" | versión #"+app.snapshot().versionId()
                            +(app.snapshot().adjusted()?" | ajuste de aplicación":"")).setBold().setFontSize(10));
                    for(var line:report.lines()) document.add(new Paragraph(line.work()+" / "+line.name()+" ("+line.kind()+") | "
                            +number(line.quantity())+" "+line.unit()+" x "+formatMoney(line.price())+" = "
                            +(line.cost()==null?"Pendiente":formatMoney(line.cost()))+" | "+line.origin()
                            +" | merma: "+number(line.waste())+"%").setFontSize(9));
                    document.add(new Paragraph("Receta - materiales: "+formatMoney(report.materials())+"; mano de obra: "+formatMoney(report.labor())
                            +"; equipo: "+formatMoney(report.equipment())+"; total: "+formatMoney(report.total())).setFontSize(9));
                }
                if (element.materials().isEmpty()) {
                    if(element.recipe()==null) document.add(new Paragraph("No materials assigned.").setFontSize(9));
                    continue;
                }
                Table table = new Table(UnitValue.createPercentArray(new float[]{3, 1, 1, 1, 2})).useAllAvailableWidth();
                for (String header : new String[]{"Material / unit", "Base qty", "Waste %", "Final qty", "Cost"}) {
                    table.addHeaderCell(createCell(header, true));
                }
                for (QuotationRoomDto.MaterialLine line : element.materials()) {
                    table.addCell(createCell(line.name() + " / " + line.unitMeasure()+" | "+line.quantityMode()+" | "+line.provenance()+(line.priceOverride()==null?"":" | tarifa ajustada "+formatMoney(line.priceOverride())), false));
                    table.addCell(createCell(number(line.requiredQuantity()), false));
                    table.addCell(createCell(number(line.wastePercentage()), false));
                    table.addCell(createCell(number(line.finalQuantity()), false));
                    table.addCell(createCell(line.calculatedCost() == null ? "Pendiente" : formatMoney(line.calculatedCost()), false));
                }
                document.add(table.setMarginBottom(10));
            }
        }
    }

    private String number(BigDecimal value) {
        return value == null ? "-" : value.toPlainString();
    }

    private void addInfoRow(Table table, String label, String value) {
        table.addCell(createCell(label, false));
        table.addCell(createCell(value != null && !value.isBlank() ? value : "-", false));
    }

    private void addCharge(Table table,String title,com.acdiorr.buildpilot.finance.CommercialPricing.Charge charge) {
        String mode=charge.mode()==com.acdiorr.buildpilot.finance.CommercialPricing.Mode.PERCENT
                ? number(charge.entered())+" % sobre "+formatMoney(charge.base()) : "importe fijo";
        addMoneyRow(table,title+" ("+mode+")",charge.amount());
    }

    private void addSupplyBreakdown(Document document,com.acdiorr.buildpilot.finance.CommercialPricing.Result pricing) {
        for(var supplier:com.acdiorr.buildpilot.finance.CommercialPricing.Supplier.values()){
            boolean client=supplier==com.acdiorr.buildpilot.finance.CommercialPricing.Supplier.CLIENT;
            document.add(new Paragraph(client?"Lista de materiales del cliente (no cobrados)":"Lista de materiales del contratista").setBold().setKeepWithNext(true));
            var rows=pricing.materials().stream().filter(m->m.supplier()==supplier).toList();
            if(rows.isEmpty()){document.add(new Paragraph("Sin materiales asignados."));continue;}
            for(var m:rows)document.add(new Paragraph(m.location()+" | "+m.name()+" | "+number(m.quantity())+" "+m.unit()
                    +" | "+(m.estimate()==null?"Pendiente":formatMoney(m.estimate()))+" | "+availability(m.availability())).setFontSize(9));
        }
    }
    private void addContractorWork(Document document,QuotationResponseDto quotation){
        if(quotation.getCoverageScope()==null)return;
        document.add(new Paragraph("Trabajos y recursos a cargo del contratista").setBold().setKeepWithNext(true));
        var scope=new java.util.HashMap<Long,com.acdiorr.buildpilot.dto.QuotationCoverage.Entry>();
        quotation.getCoverageScope().entries().forEach(entry->scope.put(entry.elementId(),entry));
        for(var room:quotation.getRooms())for(var element:room.elements()){
            var entry=scope.get(element.id());
            if(entry==null)continue;
            document.add(new Paragraph(room.levelName()+" / "+room.name()+" / "+element.name()).setBold().setFontSize(10));
            if(element.recipe()!=null)for(var r:element.recipe().snapshot().report().lines()){
                if(r.kind()==com.acdiorr.buildpilot.recipe.RecipeModels.Kind.MATERIAL)continue;
                document.add(new Paragraph(r.work()+" / "+r.name()+" | "+number(r.quantity())+" "+r.unit()+" x "
                        + formatMoney(r.price())+" = "+(r.cost()==null?"Pendiente":formatMoney(r.cost()))).setFontSize(9));
            }
            addContractorResource(document,"Mano de obra",entry.labor());
            addContractorResource(document,"Equipo",entry.equipment());
        }
    }
    private void addContractorResource(Document document,String label,com.acdiorr.buildpilot.dto.QuotationCoverage.Resource r){
        if(r==null || !Boolean.TRUE.equals(r.required()))return;
        var cost=r.quantity()==null||r.unitPrice()==null?"Pendiente":formatMoney(r.quantity().multiply(r.unitPrice()));
        document.add(new Paragraph(label+" | "+number(r.quantity())+" "+(r.unit()==null?"":r.unit())+" x "
                +(r.unitPrice()==null?"Pendiente":formatMoney(r.unitPrice()))+" = "+cost).setFontSize(9));
    }

    private String availability(com.acdiorr.buildpilot.finance.CommercialPricing.Availability state){
        return switch(state){case UNKNOWN->"Disponibilidad sin confirmar";case NOT_ORDERED->"Sin comprar";case ORDERED->"Pedido";
            case ON_SITE->"En obra";case UNAVAILABLE->"No disponible";};
    }

    private void addMoneyRow(Table table, String label, BigDecimal value) {
        table.addCell(createCell(label, false));
        table.addCell(createCell(formatMoney(value), false));
    }

    private void addPercentRow(Table table, String label, BigDecimal value) {
        table.addCell(createCell(label, false));
        BigDecimal normalized = value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
        table.addCell(createCell(normalized.toPlainString() + " %", false));
    }

    private Cell createCell(String text, boolean highlight) {
        Cell cell = new Cell().add(new Paragraph(text).setFontSize(10));
        cell.setBorder(new SolidBorder(new DeviceRgb(222, 226, 230), 1));
        cell.setPadding(6);
        if (highlight) {
            cell.setBackgroundColor(new DeviceRgb(248, 249, 250));
        }
        return cell;
    }

    private String formatMoney(BigDecimal value) {
        BigDecimal normalized = value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
        return "$ " + normalized.toPlainString();
    }
}


