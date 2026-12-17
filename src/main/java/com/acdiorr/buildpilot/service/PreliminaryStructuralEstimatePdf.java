package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.service.PreliminaryStructuralEstimateService.Estimate;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.UnitValue;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;

public final class PreliminaryStructuralEstimatePdf {
    private PreliminaryStructuralEstimatePdf() {}
    public static byte[] generate(Estimate estimate) {
        var output = new ByteArrayOutputStream();
        var snapshot = estimate.snapshot();
        var document = new Document(new PdfDocument(new PdfWriter(output)));
        try {
            document.add(new Paragraph("BuildPilot · Presupuesto preliminar estructural")
                    .setBold().setFontSize(18).setFontColor(new DeviceRgb(15, 45, 69)));
            document.add(new Paragraph(snapshot.notice()).setBold());
            if (estimate.stale()) document.add(new Paragraph("Captura desactualizada. Presupuesto histórico.").setBold());
            document.add(new Paragraph("Presupuesto #" + estimate.id() + " · Alternativa #" + estimate.selectionId()
                    + " · Captura v" + estimate.revisionNumber()));
            document.add(new Paragraph("Huella de la alternativa " + estimate.selectionHash()).setFontSize(8));
            var table = new Table(UnitValue.createPercentArray(new float[]{28, 14, 15, 28, 15})).useAllAvailableWidth();
            for (String label : List.of("Partida", "Cantidad", "Tarifa MXN", "Fuente de tarifa", "Importe MXN")) {
                table.addHeaderCell(cell(label).setBold().setBackgroundColor(new DeviceRgb(225, 235, 243)));
            }
            for (var line : snapshot.lines()) {
                table.addCell(cell(line.label()));
                table.addCell(cell(decimal(line.quantity()) + " " + line.unit()));
                table.addCell(cell(line.rate() == null ? "Pendiente" : decimal(line.rate().amount())));
                table.addCell(cell(line.rate() == null ? "Pendiente" : line.rate().source()));
                table.addCell(cell(decimal(line.subtotal())));
            }
            document.add(table);
            document.add(new Paragraph("Subtotal de partidas con tarifa (MXN): " + decimal(snapshot.subtotal())).setBold());
            if (!snapshot.beamAllocations().isEmpty()) {
                document.add(new Paragraph("Longitud de trabes por espacio responsable").setBold());
                for (var row : snapshot.beamAllocations()) {
                    document.add(new Paragraph(row.location() + ": " + decimal(row.metres()) + " m"
                            + (row.amount() == null ? "" : " · " + row.amount().setScale(2).toPlainString() + " MXN")));
                }
                document.add(new Paragraph("El desglose no se suma nuevamente. Los ejes de columna se presentan a nivel de proyecto."));
            }
            for (String item : snapshot.pending()) document.add(new Paragraph(item));
        } finally {
            document.close();
        }
        return output.toByteArray();
    }

    private static Cell cell(String text) {
        return new Cell().add(new Paragraph(text).setFontSize(10));
    }

    private static String decimal(BigDecimal value) {
        return value == null ? "Pendiente" : value.stripTrailingZeros().toPlainString();
    }
}
