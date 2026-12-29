package com.stayeasy.facturation.mapper;

import com.stayeasy.facturation.dto.InvoiceLineRequest;
import com.stayeasy.facturation.dto.InvoiceLineResponse;
import com.stayeasy.facturation.dto.InvoiceResponse;
import com.stayeasy.facturation.dto.ReservationDto;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceLine;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.entity.LineType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component
public class InvoiceMapper {

    private static final String STAY_PREFIX = "Séjour ";
    private static final String EXTRA_LABEL = "Frais de service et taxes de séjour";

    public InvoiceResponse toResponse(Invoice e) {
        InvoiceResponse r = new InvoiceResponse();
        r.setId(e.getId());
        r.setVersion(e.getVersion());
        r.setInvoiceNumber(e.getInvoiceNumber());
        r.setIdempotencyKey(e.getIdempotencyKey());
        r.setReservationId(e.getReservationId());
        r.setUserId(e.getUserId());
        r.setOwnerId(e.getOwnerId());
        r.setCustomerName(e.getCustomerName());
        r.setCustomerEmail(e.getCustomerEmail());
        r.setSubtotal(e.getSubtotal());
        r.setDiscountAmount(e.getDiscountAmount());
        r.setPromoCode(e.getPromoCode());
        r.setTaxAmount(e.getTaxAmount());
        r.setTotalAmount(e.getTotalAmount());
        r.setCurrency(e.getCurrency());
        r.setPaymentUrl(e.getPaymentUrl());
        r.setPaymentRef(e.getPaymentRef());
        r.setPaymentProvider(e.getPaymentProvider());
        r.setGatewayPaymentRef(e.getGatewayPaymentRef());
        r.setGatewayPaymentStatus(e.getGatewayPaymentStatus());
        r.setPaymentLink(e.getPaymentLink());
        r.setPaymentAttemptedAt(e.getPaymentAttemptedAt());
        r.setStatus(e.getStatus());
        r.setDueDate(e.getDueDate());
        r.setExpiresAt(e.getExpiresAt());
        r.setPaidAt(e.getPaidAt());
        r.setCancelledAt(e.getCancelledAt());
        r.setCancelReason(e.getCancelReason());
        r.setRefundRequired(e.isRefundRequired());
        r.setSentAt(e.getSentAt());
        r.setCancellationMailSentAt(e.getCancellationMailSentAt());
        r.setCancellationMailAttempts(e.getCancellationMailAttempts());
        r.setCreatedAt(e.getCreatedAt());
        r.setLines(e.getLines().stream().map(this::toLineResponse).toList());
        return r;
    }

    public InvoiceLineResponse toLineResponse(InvoiceLine line) {
        InvoiceLineResponse r = new InvoiceLineResponse();
        r.setId(line.getId());
        r.setInvoiceId(line.getInvoice() != null ? line.getInvoice().getId() : null);
        r.setLineType(line.getLineType());
        r.setDescription(line.getDescription());
        r.setQuantity(line.getQuantity());
        r.setUnitPrice(line.getUnitPrice());
        r.setLineTotal(line.getLineTotal());
        return r;
    }

    public InvoiceLine toLineEntity(InvoiceLineRequest req) {
        InvoiceLine line = new InvoiceLine();
        line.setDescription(req.getDescription());
        line.setQuantity(req.getQuantity());
        line.setUnitPrice(req.getUnitPrice());
        line.computeLineTotal();
        return line;
    }

    /** Construit une facture et ses lignes à partir de la réponse OpenFeign de reservation-service. */
    public Invoice fromReservationDto(ReservationDto dto, String invoiceNumber, BigDecimal taxRate, int dueDays) {
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(invoiceNumber);
        invoice.setReservationId(dto.getId());
        invoice.setUserId(dto.getUserId() != null ? dto.getUserId() : dto.getGuestId());
        invoice.setOwnerId(dto.getOwnerId());
        invoice.setCustomerName(dto.getGuestName() != null ? dto.getGuestName() : "Client " + invoice.getUserId());
        invoice.setCustomerEmail(dto.getCustomerEmail() != null ? dto.getCustomerEmail() : dto.getGuestEmail());
        invoice.setCurrency(dto.getCurrency() != null && !dto.getCurrency().isBlank() ? dto.getCurrency() : "TND");
        invoice.setStatus(InvoiceStatus.ISSUED);
        invoice.setDueDate(LocalDateTime.now().plusDays(dueDays));
        invoice.setExpiresAt(dto.getExpiresAt() != null ? dto.getExpiresAt() : LocalDateTime.now().plusDays(1));
        invoice.setPaymentUrl("http://localhost:3000/#pay-" + invoice.getInvoiceNumber());

        long nights = computeNights(dto.getCheckIn(), dto.getCheckOut(), dto.getNights());
        String roomLabel = dto.getRoomLabel() != null ? dto.getRoomLabel()
                : (dto.getRoomId() != null ? "Chambre #" + dto.getRoomId() : "Hébergement");
        String period = (dto.getCheckIn() != null && dto.getCheckOut() != null)
                ? " (" + dto.getCheckIn() + " au " + dto.getCheckOut() + ")"
                : "";

        BigDecimal baseAmount = dto.getTotalAmount() != null
                ? dto.getTotalAmount().setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        addStayLines(invoice, roomLabel + period, nights, dto.getNightlyPrice(), baseAmount, taxRate);
        return invoice;
    }

    /** Construit une facture à partir de l'événement RabbitMQ reservation.confirmed ou reservation.requested. */
    public Invoice fromReservationEvent(Long reservationId, Map<String, Object> m,
                                         String invoiceNumber, BigDecimal taxRate, int dueDays) {
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(invoiceNumber);
        invoice.setReservationId(reservationId);
        invoice.setUserId(m.get("userId") != null ? String.valueOf(m.get("userId")) : "unknown");
        invoice.setOwnerId(m.get("ownerId") != null ? String.valueOf(m.get("ownerId")) : null);
        invoice.setCustomerName(m.get("customerName") != null
                ? String.valueOf(m.get("customerName"))
                : "Client " + invoice.getUserId());
        if (m.get("customerEmail") != null) {
            invoice.setCustomerEmail(String.valueOf(m.get("customerEmail")));
        }
        invoice.setCurrency(m.get("currency") != null ? String.valueOf(m.get("currency")) : "TND");
        invoice.setStatus(InvoiceStatus.ISSUED);
        invoice.setDueDate(LocalDateTime.now().plusDays(dueDays));
        invoice.setExpiresAt(parseExpiresAt(m.get("expiresAt")));
        invoice.setPaymentUrl("http://localhost:3000/#pay-" + invoice.getInvoiceNumber());

        LocalDate startDate = parseDate(m.get("startDate"), m.get("checkIn"));
        LocalDate endDate = parseDate(m.get("endDate"), m.get("checkOut"));
        Long explicitNights = m.get("nights") instanceof Number n ? n.longValue() : null;
        long nights = computeNights(startDate, endDate, explicitNights);

        String roomLabel = m.get("roomLabel") != null ? String.valueOf(m.get("roomLabel"))
                : (m.get("roomId") != null ? "Chambre #" + m.get("roomId") : "Hébergement");
        String period = (startDate != null && endDate != null)
                ? " (" + startDate + " au " + endDate + ")"
                : "";

        Object rawTotal = m.get("totalPrice") != null ? m.get("totalPrice") : m.get("totalAmount");
        BigDecimal baseAmount = rawTotal != null
                ? new BigDecimal(String.valueOf(rawTotal)).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        addStayLines(invoice, roomLabel + period, nights, null, baseAmount, taxRate);
        return invoice;
    }

    /**
     * Remplace le séjour facturé (nombre de nuits et prix) par celui d'un événement reservation.updated.
     * Les lignes ajoutées à la main restent. Retourne false si la facture n'a plus de ligne de séjour.
     */
    public boolean updateStay(Invoice invoice, Map<String, Object> m, BigDecimal taxRate) {
        InvoiceLine current = invoice.getLines().stream()
                .filter(l -> l.getLineType() == LineType.ITEM && l.getDescription() != null
                        && l.getDescription().startsWith(STAY_PREFIX))
                .findFirst().orElse(null);
        Invoice fresh = fromReservationEvent(invoice.getReservationId(), m, invoice.getInvoiceNumber(), taxRate, 1);
        List<InvoiceLine> items = fresh.getLines().stream().filter(l -> l.getLineType() == LineType.ITEM).toList();
        if (current == null || items.isEmpty()) return false;

        InvoiceLine stay = items.get(0);
        current.setDescription(stay.getDescription());
        current.setQuantity(stay.getQuantity());
        current.setUnitPrice(stay.getUnitPrice());
        current.computeLineTotal();

        InvoiceLine extra = invoice.getLines().stream()
                .filter(l -> l.getLineType() == LineType.ITEM && EXTRA_LABEL.equals(l.getDescription()))
                .findFirst().orElse(null);
        if (items.size() == 1) {
            if (extra != null) invoice.getLines().remove(extra);
        } else if (extra != null) {
            extra.setUnitPrice(items.get(1).getUnitPrice());
            extra.computeLineTotal();
        } else {
            items.get(1).setInvoice(invoice); // le service recalcule ensuite les montants
            invoice.getLines().add(items.get(1));
        }
        return true;
    }

    private void addStayLines(Invoice invoice, String stayLabel, long nights,
                              BigDecimal explicitNightlyPrice, BigDecimal total, BigDecimal taxRate) {
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            invoice.recalculateAmounts(taxRate);
            return;
        }
        int qty = (int) Math.max(1L, nights);
        BigDecimal unitPrice;
        if (explicitNightlyPrice != null && explicitNightlyPrice.compareTo(BigDecimal.ZERO) > 0
                && explicitNightlyPrice.multiply(BigDecimal.valueOf(qty)).compareTo(total) <= 0) {
            unitPrice = explicitNightlyPrice.setScale(2, RoundingMode.HALF_UP);
        } else {
            unitPrice = total.divide(BigDecimal.valueOf(qty), 2, RoundingMode.DOWN);
            if (unitPrice.compareTo(BigDecimal.ZERO) <= 0) {
                qty = 1;
                unitPrice = total;
            }
        }

        InvoiceLine stayLine = new InvoiceLine();
        stayLine.setDescription(STAY_PREFIX + stayLabel);
        stayLine.setQuantity(qty);
        stayLine.setUnitPrice(unitPrice);
        invoice.addLine(stayLine, taxRate);

        BigDecimal covered = unitPrice.multiply(BigDecimal.valueOf(qty));
        BigDecimal remainder = total.subtract(covered);
        if (remainder.compareTo(BigDecimal.ZERO) > 0) {
            InvoiceLine extraLine = new InvoiceLine();
            extraLine.setDescription(EXTRA_LABEL);
            extraLine.setQuantity(1);
            extraLine.setUnitPrice(remainder);
            invoice.addLine(extraLine, taxRate);
        }
    }

    private long computeNights(LocalDate start, LocalDate end, Long explicitNights) {
        if (start != null && end != null) {
            long days = ChronoUnit.DAYS.between(start, end);
            if (days > 0) return days;
        }
        if (explicitNights != null && explicitNights > 0) {
            return explicitNights;
        }
        return 1L;
    }

    private LocalDate parseDate(Object primary, Object fallback) {
        Object val = primary != null ? primary : fallback;
        if (val == null) return null;
        try {
            return LocalDate.parse(String.valueOf(val));
        } catch (Exception e) {
            return null;
        }
    }

    private LocalDateTime parseExpiresAt(Object val) {
        if (val == null) return LocalDateTime.now().plusDays(1);
        try {
            return LocalDateTime.parse(String.valueOf(val));
        } catch (Exception e) {
            return LocalDateTime.now().plusDays(1);
        }
    }
}
