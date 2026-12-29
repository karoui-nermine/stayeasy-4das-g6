package com.stayeasy.reservation;

import com.stayeasy.reservation.client.AccommodationClient;
import com.stayeasy.reservation.client.InvoiceClient;
import com.stayeasy.reservation.dto.AccommodationDto;
import com.stayeasy.reservation.dto.InvoiceDto;
import com.stayeasy.reservation.dto.RoomDto;
import com.stayeasy.reservation.entity.Reservation;
import com.stayeasy.reservation.entity.ReservationStatus;
import com.stayeasy.reservation.repository.ReservationRepository;
import com.stayeasy.reservation.service.ReservationService;
import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Gestion par le propriétaire : chambre 1 (logement 10) à « karim », chambre 2 (logement 20) à « sonia ». */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:resaowner;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=", "eureka.client.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false", "spring.jpa.show-sql=false"})
@AutoConfigureMockMvc
class ReservationOwnerTest {

    private static final JwtRequestPostProcessor KARIM = user("karim", "PROPRIETAIRE"), SONIA = user("sonia", "PROPRIETAIRE"),
            ANA = user("ana", "VOYAGEUR_ETUDIANT"), TECH = user("karim", "EQUIPE_TECHNIQUE");
    private static final String REASON = "{\"reason\":\" Travaux dans la chambre \"}";

    @Autowired MockMvc mvc;
    @Autowired ReservationRepository repository;
    @Autowired ReservationService service;
    @MockBean AccommodationClient accommodations;
    @MockBean InvoiceClient invoices;
    @MockBean RabbitTemplate rabbit;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        RoomDto room1 = room(1, 10), room2 = room(2, 20);
        AccommodationDto home1 = home(10, "karim"), home2 = home(20, "sonia");
        when(accommodations.getRooms()).thenReturn(List.of(room1, room2));
        when(accommodations.getAccommodations()).thenReturn(List.of(home1, home2));
        when(accommodations.getRoom(1L)).thenReturn(room1);
        when(accommodations.getRoom(2L)).thenReturn(room2);
        when(accommodations.getAccommodation(10L)).thenReturn(home1);
        when(accommodations.getAccommodation(20L)).thenReturn(home2);
        when(invoices.findByReservation(any())).thenThrow(mock(FeignException.NotFound.class));
    }

    @Test
    void eachOwnerSeesOnlyTheReservationsOfHisCurrentRooms() throws Exception {
        Long missingCopy = save(1, null, "PENDING", 1), oldCopy = save(2, "karim", "PENDING", 1);
        Reservation trip = repository.findById(save(2, "sonia", "PENDING", 5)).orElseThrow();
        trip.setGuestId("karim"); // Karim voyage chez Sonia : ce n'est pas une demande reçue
        repository.save(trip);
        call(HttpMethod.GET, "", KARIM, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(missingCopy));
        call(HttpMethod.GET, "", SONIA, null).andExpect(jsonPath("$.length()").value(2));
        call(HttpMethod.GET, "/" + oldCopy, KARIM, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, "/" + missingCopy, KARIM, null).andExpect(status().isOk());
        call(HttpMethod.GET, "/user/karim", KARIM, null).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void onlyTheCurrentOwnerDecides() throws Exception {
        Long id = save(1, "sonia", "PENDING", 1); // copie ancienne : le logement est à Karim
        for (JwtRequestPostProcessor other : List.of(SONIA, ANA, TECH)) {
            call(HttpMethod.PATCH, "/" + id + "/confirm", other, null).andExpect(status().isForbidden());
            call(HttpMethod.PATCH, "/" + id + "/reject", other, REASON).andExpect(status().isForbidden());
        }
        assertEquals("PENDING", statusOf(id));
        verifyNoInteractions(rabbit);
        call(HttpMethod.PATCH, "/" + id + "/confirm", KARIM, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED")).andExpect(jsonPath("$.ownerId").value("karim"));
        verify(rabbit).convertAndSend(eq("stayeasy.events"), eq("reservation.confirmed"), any(Object.class));
    }

    @Test
    void refusingNeedsAReasonAndTellsTheGuest() throws Exception {
        Long id = save(1, "karim", "PENDING", 1);
        for (String body : List.of("{}", "{\"reason\":\"  \"}", "{\"reason\":\"" + "a".repeat(251) + "\"}")) {
            call(HttpMethod.PATCH, "/" + id + "/reject", KARIM, body).andExpect(status().isBadRequest());
        }
        call(HttpMethod.PATCH, "/" + id + "/reject", KARIM, REASON).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.cancelReason").isEmpty())
                .andExpect(jsonPath("$.rejectionReason").value("Travaux dans la chambre"));
        verify(rabbit).convertAndSend(eq("stayeasy.events"), eq("reservation.cancelled"), (Object) argThat(m ->
                "REJECTED".equals(((Map<?, ?>) m).get("status")) && "ana".equals(((Map<?, ?>) m).get("userId"))
                        && "Travaux dans la chambre".equals(((Map<?, ?>) m).get("rejectionReason"))));
        // Les dates sont de nouveau libres
        assertFalse(repository.overlaps(1L, LocalDate.of(2030, 1, 1), LocalDate.of(2030, 1, 3)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "REJECTED", "CANCELLED"})
    void aDecisionIsOnlyPossibleOnAPendingRequest(String status) throws Exception {
        Long id = save(1, "karim", status, 1);
        call(HttpMethod.PATCH, "/" + id + "/confirm", KARIM, null).andExpect(status().isConflict());
        call(HttpMethod.PATCH, "/" + id + "/reject", KARIM, REASON).andExpect(status().isConflict());
        assertEquals(status, statusOf(id));
        verifyNoInteractions(rabbit);
    }

    @Test
    void allowedTransitions() {
        for (ReservationStatus target : ReservationStatus.values()) {
            assertEquals(target != ReservationStatus.PENDING, ReservationStatus.PENDING.canMoveTo(target));
            assertEquals(target == ReservationStatus.CANCELLED, ReservationStatus.CONFIRMED.canMoveTo(target));
            assertFalse(ReservationStatus.REJECTED.canMoveTo(target));
            assertFalse(ReservationStatus.CANCELLED.canMoveTo(target));
        }
    }

    @Test
    void theOwnerCannotActInTheGuestsPlace() throws Exception {
        Long id = save(1, "karim", "PENDING", 1);
        call(HttpMethod.PATCH, "/" + id + "/cancel", KARIM, null).andExpect(status().isForbidden());
        call(HttpMethod.PUT, "/" + id, KARIM, "{\"checkOut\":\"2030-01-09\"}").andExpect(status().isForbidden());
        call(HttpMethod.DELETE, "/" + id, KARIM, null).andExpect(status().isForbidden());
        call(HttpMethod.PATCH, "/" + id + "/cancel", ANA, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancelReason").value("CLIENT_CANCELLED"));
    }

    @Test
    void twoConfirmedReservationsNeverShareTheSameDates() throws Exception {
        Long first = save(1, "karim", "PENDING", 1), overlapping = save(1, "karim", "PENDING", 2),
                next = save(1, "karim", "PENDING", 3), otherRoom = save(2, "sonia", "PENDING", 1);
        call(HttpMethod.PATCH, "/" + first + "/confirm", KARIM, null).andExpect(status().isOk());
        call(HttpMethod.PATCH, "/" + overlapping + "/confirm", KARIM, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("occupe déjà")));
        call(HttpMethod.PATCH, "/" + next + "/confirm", KARIM, null).andExpect(status().isOk()); // départ = arrivée : permis
        call(HttpMethod.PATCH, "/" + otherRoom + "/confirm", SONIA, null).andExpect(status().isOk());
        // Un paiement ne passe pas outre : annulée, et la facturation reçoit l'annulation pour rembourser
        service.onPaymentSucceeded(overlapping, "7");
        assertEquals("CANCELLED", statusOf(overlapping));
    }

    @Test
    void theOwnerSeesWhyARequestCannotBeAcceptedButCanStillRefuseIt() throws Exception {
        Long ok = save(1, "karim", "PENDING", 1), past = save(1, "karim", "PENDING", 10), taken = save(2, "sonia", "PENDING", 1);
        save(2, "sonia", "CONFIRMED", 2);
        Reservation old = repository.findById(past).orElseThrow();
        old.setCheckIn(LocalDate.now().minusDays(1));
        repository.save(old);
        call(HttpMethod.GET, "/" + ok + "/availability", KARIM, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.datesValid").value(true)).andExpect(jsonPath("$.roomAvailable").value(true))
                .andExpect(jsonPath("$.datesFree").value(true)).andExpect(jsonPath("$.problem").isEmpty());
        for (JwtRequestPostProcessor other : List.of(SONIA, ANA)) {
            call(HttpMethod.GET, "/" + ok + "/availability", other, null).andExpect(status().isForbidden());
        }
        call(HttpMethod.GET, "/" + past + "/availability", KARIM, null).andExpect(jsonPath("$.datesValid").value(false));
        call(HttpMethod.PATCH, "/" + past + "/confirm", KARIM, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("déjà passée")));
        call(HttpMethod.GET, "/" + taken + "/availability", SONIA, null).andExpect(jsonPath("$.datesFree").value(false));

        RoomDto broken = room(1, 10);
        broken.setStatus("EN_MAINTENANCE");
        when(accommodations.getRoom(1L)).thenReturn(broken);
        call(HttpMethod.GET, "/" + ok + "/availability", KARIM, null).andExpect(jsonPath("$.roomAvailable").value(false));
        call(HttpMethod.PATCH, "/" + ok + "/confirm", KARIM, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("pas disponible")));
        assertEquals("PENDING", statusOf(ok));
        call(HttpMethod.PATCH, "/" + ok + "/reject", KARIM, REASON).andExpect(status().isOk());
    }

    @Test
    void aStayCannotStartInThePast() throws Exception {
        LocalDate today = LocalDate.now();
        String dates = "\"checkIn\":\"%s\",\"checkOut\":\"" + today.plusDays(2) + "\"}";
        String create = "{\"roomId\":1,\"guestId\":\"ana\"," + dates;
        call(HttpMethod.POST, "", ANA, create.formatted(today.minusDays(1))).andExpect(status().isBadRequest());
        call(HttpMethod.POST, "", KARIM, create.formatted(today)).andExpect(status().isForbidden()); // un propriétaire ne réserve pas
        call(HttpMethod.POST, "", ANA, create.formatted(today)).andExpect(status().is2xxSuccessful());
        Long id = save(1, "karim", "PENDING", 1);
        call(HttpMethod.PUT, "/" + id, ANA, ("{" + dates).formatted(today.minusDays(1))).andExpect(status().isBadRequest());
    }

    @Test
    void aLatePaymentNeverRevivesARefusedReservation() {
        Long id = save(1, "karim", "REJECTED", 1);
        service.onPaymentSucceeded(id, "7");
        assertEquals("REJECTED", statusOf(id));
        verify(rabbit).convertAndSend(eq("stayeasy.events"), eq("reservation.cancelled"), any(Object.class));
        service.onPaymentFailed(id, "PAYMENT_REFUSED");
        assertEquals("REJECTED", statusOf(id));
    }

    @Test
    void paymentStillConfirmsAndAnUnpaidReservationIsStillCancelled() throws Exception {
        Long paid = save(1, "karim", "PENDING", 1), unpaid = save(1, "karim", "PENDING", 5);
        service.onPaymentSucceeded(paid, "7");
        assertEquals("CONFIRMED", statusOf(paid));
        service.onPaymentFailed(paid, "PAYMENT_REFUSED"); // message en retard : ignoré
        assertEquals("CONFIRMED", statusOf(paid));
        call(HttpMethod.PATCH, "/" + unpaid + "/confirm", KARIM, null).andExpect(status().isOk());
        service.onPaymentFailed(unpaid, "PAYMENT_REFUSED");
        assertEquals("CANCELLED", statusOf(unpaid));
    }

    @Test
    void refusingIsBlockedDuringOrAfterThePayment() throws Exception {
        Long id = save(1, "karim", "PENDING", 1);
        InvoiceDto invoice = new InvoiceDto();
        invoice.setInvoiceNumber("INV-1");
        invoice.setStatus("ISSUED");
        invoice.setGatewayPaymentRef("tr_1");
        invoice.setGatewayPaymentStatus("open");
        doReturn(invoice).when(invoices).findByReservation(id);
        doReturn(invoice).when(invoices).verifyPayment("tr_1");
        call(HttpMethod.PATCH, "/" + id + "/reject", KARIM, REASON).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("paiement est en cours")));
        invoice.setStatus("PAID");
        call(HttpMethod.PATCH, "/" + id + "/reject", KARIM, REASON).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("déjà payée")));
        assertEquals("PENDING", statusOf(id));
    }

    @Test
    void nothingIsShownOrDecidedWhenTheOwnerCannotBeVerified() throws Exception {
        Long id = save(1, "karim", "PENDING", 1);
        when(accommodations.getRoom(1L)).thenThrow(new IllegalStateException("arrêté"));
        when(accommodations.getRooms()).thenThrow(new IllegalStateException("arrêté"));
        call(HttpMethod.GET, "", KARIM, null).andExpect(status().isServiceUnavailable());
        call(HttpMethod.PATCH, "/" + id + "/confirm", KARIM, null).andExpect(status().isServiceUnavailable());
        call(HttpMethod.PATCH, "/" + id + "/reject", KARIM, REASON).andExpect(status().isServiceUnavailable());
        call(HttpMethod.GET, "/user/ana", ANA, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        assertEquals("PENDING", statusOf(id));
    }

    @Test
    void theStatusDoesNotChangeWhenTheGuestCannotBeTold() {
        Long id = save(1, "karim", "PENDING", 1);
        doThrow(new AmqpConnectException(new RuntimeException("arrêté"))).when(rabbit).convertAndSend(anyString(), anyString(), any(Object.class));
        assertThrows(Exception.class, () -> call(HttpMethod.PATCH, "/" + id + "/reject", KARIM, REASON));
        assertThrows(Exception.class, () -> call(HttpMethod.PATCH, "/" + id + "/confirm", KARIM, null));
        assertEquals("PENDING", statusOf(id));
    }

    /** Séjour de deux nuits qui commence le « day » janvier 2030. */
    private Long save(long roomId, String ownerId, String status, int day) {
        Reservation r = new Reservation();
        r.setRoomId(roomId);
        r.setGuestId("ana");
        r.setGuestName("Ana");
        r.setOwnerId(ownerId);
        r.setStatus(status);
        r.setCheckIn(LocalDate.of(2030, 1, day));
        r.setCheckOut(LocalDate.of(2030, 1, day + 2));
        r.setTotalAmount(new BigDecimal("200"));
        return repository.save(r).getId();
    }

    private String statusOf(Long id) {
        return repository.findById(id).orElseThrow().getStatus();
    }

    private ResultActions call(HttpMethod method, String path, JwtRequestPostProcessor user, String body) throws Exception {
        return mvc.perform(request(method, "/api/reservations" + path).with(user).contentType("application/json").content(body == null ? "" : body));
    }

    private static RoomDto room(long id, long accommodationId) {
        RoomDto room = new RoomDto();
        room.setId(id);
        room.setAccommodationId(accommodationId);
        room.setStatus("DISPONIBLE");
        room.setPrice(new BigDecimal("100"));
        return room;
    }

    private static AccommodationDto home(long id, String ownerId) {
        AccommodationDto home = new AccommodationDto();
        home.setId(id);
        home.setOwnerId(ownerId);
        return home;
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(j -> j.subject(id)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
