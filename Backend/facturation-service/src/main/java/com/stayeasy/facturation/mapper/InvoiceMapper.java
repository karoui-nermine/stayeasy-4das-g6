package com.stayeasy.facturation.mapper;

import com.stayeasy.facturation.dto.InvoiceLineRequest;
import com.stayeasy.facturation.dto.InvoiceLineResponse;
import com.stayeasy.facturation.dto.InvoiceResponse;
import com.stayeasy.facturation.dto.ReservationDto;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceLine;
import com.stayeasy.facturation.entity.InvoiceStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

@Component
public class InvoiceMapper {

    public InvoiceResponse toResponse(Invoice e) {
        InvoiceResponse r = new InvoiceResponse();
        r.setId(e.getId());
        r.setInvoiceNumber(e.getInvoiceNumber());
        r.setReservationId(e.getReservationId());
        r.setUserId(e.getUserId());
        r.setOwnerId(e.getOwnerId());
        r.setCustomerName(e.getCustomerName());
        r.setTotalAmount(e.getTotalAmount());
        r.setCurrency(e.getCurrency());
        r.setPaymentUrl(e.getPaymentUrl());
        r.setPaymentRef(e.getPaymentRef());
        r.setStatus(e.getStatus());
        r.setExpiresAt(e.getExpiresAt());
        r.setPaidAt(e.getPaidAt());
        r.setCreatedAt(e.getCreatedAt());
        r.setLines(e.getLines().stream().map(this::toLineResponse).toList());
        return r;
    }

    public InvoiceLineResponse toLineResponse(InvoiceLine line) {
        InvoiceLineResponse r = new InvoiceLineResponse();
        r.setId(line.getId());
        r.setInvoiceId(line.getInvoice() != null ? line.getInvoice().getId() : null);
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

    public String generateInvoiceNumber(Long reservationId) {
        if (reservationId != null) {
            return "FAC-" + Year.now() + "-R" + String.format("%04d", reservationId);
        }
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return "FAC-" + Year.now() + "-" + suffix;
    }

    /** Construit une facture et ses lignes à partir de la réponse OpenFeign de reservation-service. */
    public Invoice fromReservationDto(ReservationDto dto) {
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(generateInvoiceNumber(dto.getId()));
        invoice.setReservationId(dto.getId());
        invoice.setUserId(dto.getUserId() != null ? dto.getUserId() : dto.getGuestId());
        invoice.setOwnerId(dto.getOwnerId());
        invoice.setCustomerName(dto.getGuestName() != null ? dto.getGuestName() : "Client " + invoice.getUserId());
        invoice.setCurrency(dto.getCurrency() != null && !dto.getCurrency().isBlank() ? dto.getCurrency() : "TND");
        invoice.setStatus(InvoiceStatus.ISSUED);
        invoice.setExpiresAt(dto.getExpiresAt() != null ? dto.getExpiresAt() : LocalDateTime.now().plusDays(1));
        invoice.setPaymentUrl("http://localhost:3000/#pay-" + invoice.getInvoiceNumber());

        long nights = computeNights(dto.getCheckIn(), dto.getCheckOut(), dto.getNights());
        String roomLabel = dto.getRoomLabel() != null ? dto.getRoomLabel()
                : (dto.getRoomId() != null ? "Chambre #" + dto.getRoomId() : "Hébergement");
        String period = (dto.getCheckIn() != null && dto.getCheckOut() != null)
                ? " (" + dto.getCheckIn() + " au " + dto.getCheckOut() + ")"
                : "";

        BigDecimal total = dto.getTotalAmount() != null
                ? dto.getTotalAmount().setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        addStayLines(invoice, roomLabel + period, nights, dto.getNightlyPrice(), total);
        return invoice;
    }

    /** Construit une facture à partir de l'événement RabbitMQ reservation.confirmed ou reservation.requested. */
    public Invoice fromReservationEvent(Long reservationId, Map<String, Object> m) {
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(generateInvoiceNumber(reservationId));
        invoice.setReservationId(reservationId);
        invoice.setUserId(m.get("userId") != null ? String.valueOf(m.get("userId")) : "unknown");
        invoice.setOwnerId(m.get("ownerId") != null ? String.valueOf(m.get("ownerId")) : null);
        invoice.setCustomerName(m.get("customerName") != null
                ? String.valueOf(m.get("customerName"))
                : "Client " + invoice.getUserId());
        invoice.setCurrency(m.get("currency") != null ? String.valueOf(m.get("currency")) : "TND");
        invoice.setStatus(InvoiceStatus.ISSUED);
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
        BigDecimal total = rawTotal != null
                ? new BigDecimal(String.valueOf(rawTotal)).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        addStayLines(invoice, roomLabel + period, nights, null, total);
        return invoice;
    }

    private void addStayLines(Invoice invoice, String stayLabel, long nights,
                              BigDecimal explicitNightlyPrice, BigDecimal total) {
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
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
        stayLine.setDescription("Séjour " + stayLabel);
        stayLine.setQuantity(qty);
        stayLine.setUnitPrice(unitPrice);
        invoice.addLine(stayLine);

        BigDecimal covered = unitPrice.multiply(BigDecimal.valueOf(qty));
        BigDecimal remainder = total.subtract(covered);
        if (remainder.compareTo(BigDecimal.ZERO) > 0) {
            InvoiceLine extraLine = new InvoiceLine();
            extraLine.setDescription("Frais de service et taxes de séjour");
            extraLine.setQuantity(1);
            extraLine.setUnitPrice(remainder);
            invoice.addLine(extraLine);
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
