package com.stayeasy.facturation.service;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceLine;
import com.stayeasy.facturation.entity.InvoiceStatus;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;

/** Génère un export PDF lisible d'une facture via OpenPDF. */
@Service
public class InvoicePdfService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public byte[] generate(Invoice invoice) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, Color.DARK_GRAY);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.BLACK);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);

            doc.add(new Paragraph("StayEasy - Facture " + invoice.getInvoiceNumber(), titleFont));
            doc.add(new Paragraph(" "));

            if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
                Font redFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, Color.RED);
                doc.add(new Paragraph("[ ANNULÉE ]", redFont));
                doc.add(new Paragraph(" "));
            } else if (invoice.getStatus() == InvoiceStatus.PAID) {
                Font greenFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, new Color(0, 128, 0));
                doc.add(new Paragraph("[ PAYÉE ]", greenFont));
                doc.add(new Paragraph(" "));
            }

            doc.add(new Paragraph("Client : " + (invoice.getCustomerName() != null ? invoice.getCustomerName() : "-"), normalFont));
            doc.add(new Paragraph("Statut : " + invoice.getStatus(), normalFont));
            doc.add(new Paragraph("Date d'émission : " + (invoice.getCreatedAt() != null ? invoice.getCreatedAt().format(DATE_FMT) : "-"), normalFont));
            doc.add(new Paragraph("Date d'échéance : " + (invoice.getDueDate() != null ? invoice.getDueDate().format(DATE_FMT) : "-"), normalFont));
            doc.add(new Paragraph(" "));

            PdfPTable table = new PdfPTable(5);
            table.setWidthPercentage(100);
            table.setWidths(new float[]{1.2f, 3.8f, 1.0f, 1.5f, 1.5f});

            addHeaderCell(table, "Type", boldFont);
            addHeaderCell(table, "Description", boldFont);
            addHeaderCell(table, "Qté", boldFont);
            addHeaderCell(table, "Prix unitaire", boldFont);
            addHeaderCell(table, "Total ligne", boldFont);

            for (InvoiceLine line : invoice.getLines()) {
                table.addCell(new Phrase(line.getLineType() != null ? line.getLineType().name() : "ITEM", normalFont));
                table.addCell(new Phrase(line.getDescription(), normalFont));
                table.addCell(new Phrase(String.valueOf(line.getQuantity()), normalFont));
                table.addCell(new Phrase(line.getUnitPrice() + " " + invoice.getCurrency(), normalFont));
                table.addCell(new Phrase(line.getLineTotal() + " " + invoice.getCurrency(), normalFont));
            }
            doc.add(table);
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Sous-total : " + invoice.getSubtotal() + " " + invoice.getCurrency(), normalFont));
            doc.add(new Paragraph("Remise" + (invoice.getPromoCode() != null ? " (code " + invoice.getPromoCode() + ")" : "") + " : -" + invoice.getDiscountAmount() + " " + invoice.getCurrency(), normalFont));
            doc.add(new Paragraph("Taxe : " + invoice.getTaxAmount() + " " + invoice.getCurrency(), normalFont));
            doc.add(new Paragraph("Total TTC : " + invoice.getTotalAmount() + " " + invoice.getCurrency(), boldFont));

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Erreur lors de la génération du PDF : " + e.getMessage(), e);
        }
    }

    private void addHeaderCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(new Color(230, 230, 230));
        cell.setPadding(5);
        table.addCell(cell);
    }
}
