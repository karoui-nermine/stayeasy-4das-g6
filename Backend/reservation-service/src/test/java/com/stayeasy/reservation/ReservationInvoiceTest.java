package com.stayeasy.reservation;

import com.stayeasy.reservation.client.AccommodationClient;
import com.stayeasy.reservation.client.InvoiceClient;
import com.stayeasy.reservation.dto.InvoiceDto;
import com.stayeasy.reservation.entity.Reservation;
import com.stayeasy.reservation.repository.ReservationRepository;
import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Changer les dates ou supprimer une réservation prévient la facturation, sauf si la facture est payée ou en cours de paiement. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:resafac;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=", "eureka.client.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false", "spring.jpa.show-sql=false"})
@AutoConfigureMockMvc
class ReservationInvoiceTest {

    @Autowired MockMvc mvc;
    @Autowired ReservationRepository repository;
    @Autowired com.stayeasy.reservation.listener.PaymentListener listener;
    @MockBean AccommodationClient accommodations;
    @MockBean InvoiceClient invoices;
    @MockBean RabbitTemplate rabbit;
    private Long id;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        Reservation r = new Reservation();
        r.setRoomId(1L);
        r.setGuestId("ana");
        r.setOwnerId("owner");
        r.setCheckIn(LocalDate.of(2030, 1, 1));
        r.setCheckOut(LocalDate.of(2030, 1, 3));
        r.setTotalAmount(new BigDecimal("200"));
        id = repository.save(r).getId();
    }

    @Test
    void newDatesPublishTheNewAmount() throws Exception {
        when(invoices.findByReservation(id)).thenReturn(invoice("ISSUED", null, null));
        change().andExpect(status().isOk()).andExpect(jsonPath("$.totalAmount").value(400.0));
        verify(rabbit).convertAndSend(eq("stayeasy.events"), eq("reservation.updated"), (Object) argThat(m ->
                new BigDecimal("400").compareTo((BigDecimal) ((Map<?, ?>) m).get("totalAmount")) == 0
                        && Long.valueOf(4).equals(((Map<?, ?>) m).get("nights"))));
    }

    /** Facture annulée à la main : la réservation est annulée aussi et ses dates sont libérées. */
    @Test
    void aCancelledInvoiceCancelsItsReservation() {
        listener.on(Map.of("invoiceId", 3), "invoice.cancelled"); // facture sans réservation : ignorée
        listener.on(Map.of("reservationId", id, "invoiceId", 3), "invoice.cancelled");
        Reservation r = repository.findById(id).orElseThrow();
        assertEquals("CANCELLED", r.getStatus());
        assertEquals("INVOICE_CANCELLED", r.getCancelReason());
        verify(rabbit).convertAndSend(eq("stayeasy.events"), eq("reservation.cancelled"),
                (Object) argThat(m -> "INVOICE_CANCELLED".equals(((Map<?, ?>) m).get("cancelReason"))));
    }

    @Test
    void deletingCancelsTheUnpaidInvoice() throws Exception {
        when(invoices.findByReservation(id)).thenReturn(invoice("ISSUED", null, null));
        delete().andExpect(status().isNoContent());
        assertFalse(repository.existsById(id));
        verify(rabbit).convertAndSend(eq("stayeasy.events"), eq("reservation.cancelled"), (Object) argThat(m ->
                id.equals(((Map<?, ?>) m).get("reservationId"))));
    }

    @Test
    void aPaidInvoiceOrAnOpenPaymentBlocksBoth() throws Exception {
        when(invoices.findByReservation(id)).thenReturn(invoice("PAID", "tr_1", null));
        change().andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("déjà payée")));
        delete().andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("déjà payée")));
        when(invoices.findByReservation(id)).thenReturn(invoice("ISSUED", "tr_1", null));
        when(invoices.verifyPayment("tr_1")).thenReturn(invoice("ISSUED", "tr_1", "open"));
        change().andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("paiement est en cours")));
        delete().andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("paiement est en cours")));
        assertUnchanged();
        when(invoices.verifyPayment("tr_1")).thenReturn(invoice("ISSUED", "tr_1", "expired"));
        change().andExpect(status().isOk());
    }

    @Test
    void nothingChangesWhenInvoicingOrTheMessageBrokerIsDown() throws Exception {
        when(invoices.findByReservation(id)).thenThrow(new IllegalStateException("arrêté"));
        change().andExpect(status().isServiceUnavailable());
        delete().andExpect(status().isServiceUnavailable());
        assertUnchanged();
        reset(invoices);
        when(invoices.findByReservation(id)).thenThrow(mock(FeignException.NotFound.class)); // aucune facture
        doThrow(new AmqpConnectException(new RuntimeException("arrêté"))).when(rabbit).convertAndSend(anyString(), anyString(), any(Object.class));
        assertThrows(Exception.class, this::change);
        assertThrows(Exception.class, this::delete);
        Reservation r = repository.findById(id).orElseThrow();
        assertEquals(LocalDate.of(2030, 1, 3), r.getCheckOut());
    }

    private void assertUnchanged() {
        assertEquals(LocalDate.of(2030, 1, 3), repository.findById(id).orElseThrow().getCheckOut());
        verifyNoInteractions(rabbit);
    }

    private ResultActions change() throws Exception {
        return call(HttpMethod.PUT);
    }

    private ResultActions delete() throws Exception {
        return call(HttpMethod.DELETE);
    }

    private ResultActions call(HttpMethod method) throws Exception {
        return mvc.perform(request(method, "/api/reservations/" + id).contentType("application/json")
                .with(jwt().jwt(j -> j.subject("ana")).authorities(new SimpleGrantedAuthority("ROLE_VOYAGEUR_ETUDIANT")))
                .content("{\"checkIn\":\"2030-01-01\",\"checkOut\":\"2030-01-05\"}"));
    }

    private static InvoiceDto invoice(String status, String payment, String paymentStatus) {
        InvoiceDto dto = new InvoiceDto();
        dto.setInvoiceNumber("INV-1");
        dto.setStatus(status);
        dto.setGatewayPaymentRef(payment);
        dto.setGatewayPaymentStatus(paymentStatus);
        return dto;
    }
}
