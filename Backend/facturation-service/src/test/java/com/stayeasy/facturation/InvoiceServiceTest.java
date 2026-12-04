package com.stayeasy.facturation;

import com.stayeasy.facturation.client.ReservationClient;
import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.exception.ConflictException;
import com.stayeasy.facturation.exception.ResourceNotFoundException;
import com.stayeasy.facturation.exception.ServiceUnavailableException;
import com.stayeasy.facturation.mapper.InvoiceMapper;
import com.stayeasy.facturation.repository.InvoiceLineRepository;
import com.stayeasy.facturation.repository.InvoiceRepository;
import com.stayeasy.facturation.service.EventPublisher;
import com.stayeasy.facturation.service.InvoiceService;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceTest {

    @Mock
    private InvoiceRepository repository;
    @Mock
    private InvoiceLineRepository lineRepository;
    @Mock
    private EventPublisher events;
    @Mock
    private ReservationClient reservationClient;

    private InvoiceService service;

    @BeforeEach
    void setUp() {
        service = new InvoiceService(repository, lineRepository, new InvoiceMapper(), events, reservationClient);
    }

    @Test
    void createManualInvoiceComputesTotalFromLines() {
        InvoiceCreateRequest req = new InvoiceCreateRequest();
        req.setUserId("u1");
        req.setCustomerName("Lina");
        InvoiceLineRequest l1 = new InvoiceLineRequest();
        l1.setDescription("Nuitées");
        l1.setQuantity(3);
        l1.setUnitPrice(new BigDecimal("100.00"));
        InvoiceLineRequest l2 = new InvoiceLineRequest();
        l2.setDescription("Ménage");
        l2.setQuantity(1);
        l2.setUnitPrice(new BigDecimal("25.50"));
        req.setLines(List.of(l1, l2));

        when(repository.existsByInvoiceNumber(any())).thenReturn(false);
        when(repository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceResponse res = service.create(req);
        assertEquals(InvoiceStatus.ISSUED, res.getStatus());
        assertEquals(new BigDecimal("325.50"), res.getTotalAmount());
        assertEquals(2, res.getLines().size());
    }

    @Test
    void statusTransitionsAreStrictlyControlled() {
        Invoice invoice = new Invoice();
        invoice.setId(1L);
        invoice.setInvoiceNumber("FAC-2026-TEST");
        invoice.setStatus(InvoiceStatus.ISSUED);

        when(repository.findById(1L)).thenReturn(Optional.of(invoice));
        when(repository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceResponse paid = service.pay(1L, "REF-123");
        assertEquals(InvoiceStatus.PAID, paid.getStatus());
        assertEquals("REF-123", paid.getPaymentRef());
        assertNotNull(paid.getPaidAt());

        assertThrows(ConflictException.class, () -> service.cancel(1L));
        assertThrows(ConflictException.class, () -> service.pay(1L, "REF-456"));
    }

    @Test
    void feignHandles404And503AndCreatesMultiLineInvoice() {
        ReservationDto dto = new ReservationDto();
        dto.setId(10L);
        dto.setRoomId(101L);
        dto.setRoomLabel("Studio S+1");
        dto.setUserId("u10");
        dto.setGuestName("Karim");
        dto.setCheckIn(LocalDate.of(2026, 12, 15));
        dto.setCheckOut(LocalDate.of(2026, 12, 18));
        dto.setNights(3L);
        dto.setNightlyPrice(new BigDecimal("120.00"));
        dto.setTotalAmount(new BigDecimal("385.00"));

        when(repository.existsByReservationId(10L)).thenReturn(false);
        when(repository.existsByInvoiceNumber(any())).thenReturn(false);
        when(reservationClient.getReservation(10L)).thenReturn(dto);
        when(repository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceResponse res = service.createFromReservation(10L);
        assertEquals(new BigDecimal("385.00"), res.getTotalAmount());
        assertEquals(2, res.getLines().size());

        Request dummyReq = Request.create(Request.HttpMethod.GET, "/api/reservations/999",
                Map.of(), null, StandardCharsets.UTF_8, new RequestTemplate());
        when(repository.existsByReservationId(999L)).thenReturn(false);
        when(reservationClient.getReservation(999L))
                .thenThrow(new FeignException.NotFound("Not found", dummyReq, null, null));
        assertThrows(ResourceNotFoundException.class, () -> service.createFromReservation(999L));

        when(repository.existsByReservationId(20L)).thenReturn(false);
        when(reservationClient.getReservation(20L)).thenThrow(new RuntimeException("Connection refused"));
        assertThrows(ServiceUnavailableException.class, () -> service.createFromReservation(20L));
    }

    @Test
    void rabbitReservationConfirmedIsIdempotentAndPublishesInvoiceCreated() {
        Map<String, Object> msg = Map.of(
                "reservationId", 50,
                "userId", "u50",
                "totalPrice", 300.00,
                "roomId", 101,
                "startDate", "2026-12-20",
                "endDate", "2026-12-23"
        );

        when(repository.existsByReservationId(50L)).thenReturn(false).thenReturn(true);
        when(repository.existsByInvoiceNumber(any())).thenReturn(false);
        when(repository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice i = inv.getArgument(0);
            i.setId(77L);
            return i;
        });

        service.onReservationConfirmed(50L, msg);
        service.onReservationConfirmed(50L, msg);

        verify(repository, times(1)).save(any(Invoice.class));
        verify(events, times(1)).publish(eq("invoice.created"), any());
    }
}
