package com.stayeasy.facturation;

import com.stayeasy.facturation.client.ReservationClient;
import com.stayeasy.facturation.client.ReservationGateway;
import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.exception.ServiceUnavailableException;
import com.stayeasy.facturation.service.InvoiceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:facturation_test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "eureka.client.enabled=false",
        "spring.rabbitmq.host=localhost",
        "app.invoice.tax-rate=0.19",
        "app.invoice.service-fee-rate=0",
        "app.invoice.service-fee-fixed=0",
        "app.invoice.due-days=7",
        "app.security.enabled=false",
        "resilience4j.retry.instances.reservationClient.wait-duration=10ms"
})
class InvoiceIntegrationTest {

    @Autowired
    private InvoiceService invoiceService;

    @Autowired
    private ReservationGateway reservationGateway;

    @MockBean
    private ReservationClient reservationClient;

    @Test
    void sequentialNumberingIdempotencyFiltersPaginationAndStatsWorkEndToEnd() {
        InvoiceCreateRequest r1 = new InvoiceCreateRequest();
        r1.setUserId("u-int-1");
        r1.setOwnerId("owner-int");
        r1.setCustomerName("Client 1");
        InvoiceLineRequest l1 = new InvoiceLineRequest();
        l1.setDescription("Séjour A");
        l1.setQuantity(2);
        l1.setUnitPrice(new BigDecimal("100.00"));
        r1.setLines(List.of(l1));

        InvoiceService.InvoiceCreationResult first = invoiceService.createWithIdempotency(r1, "idem-key-1");
        assertTrue(first.created());
        InvoiceResponse inv1 = first.invoice();
        assertTrue(inv1.getInvoiceNumber().matches("INV-\\d{4}-\\d{4}"));
        assertEquals(new BigDecimal("200.00"), inv1.getSubtotal());
        assertEquals(new BigDecimal("38.00"), inv1.getTaxAmount());
        assertEquals(new BigDecimal("238.00"), inv1.getTotalAmount());

        InvoiceService.InvoiceCreationResult second = invoiceService.createWithIdempotency(r1, "idem-key-1");
        assertFalse(second.created());
        assertEquals(inv1.getId(), second.invoice().getId());

        invoiceService.pay(inv1.getId(), "REF-INT-1");

        PageResponse<InvoiceResponse> page = invoiceService.findAll(
                InvoiceStatus.PAID, "owner-int", null, null, null,
                new BigDecimal("200.00"), new BigDecimal("300.00"), 0, 10, "createdAt,desc");
        assertEquals(1, page.getTotalElements());

        InvoiceStatsResponse stats = invoiceService.getStats("owner-int", null, null);
        assertEquals(1L, stats.getCountByStatus().get(InvoiceStatus.PAID));
        assertEquals(new BigDecimal("238.00"), stats.getTotalPaid());
    }

    @Test
    void resilience4jRetriesThenSucceedsAndFallbackReturns503() {
        ReservationDto okDto = new ReservationDto();
        okDto.setId(77L);
        okDto.setUserId("u77");
        okDto.setTotalAmount(new BigDecimal("100.00"));

        when(reservationClient.getReservation(77L))
                .thenThrow(new RuntimeException("timeout 1"))
                .thenThrow(new RuntimeException("timeout 2"))
                .thenReturn(okDto);

        ReservationDto res = reservationGateway.getReservation(77L);
        assertEquals(77L, res.getId());
        verify(reservationClient, times(3)).getReservation(77L);

        when(reservationClient.getReservation(88L)).thenThrow(new RuntimeException("down"));
        assertThrows(ServiceUnavailableException.class, () -> reservationGateway.getReservation(88L));
    }
}
