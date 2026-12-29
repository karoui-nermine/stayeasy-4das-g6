package com.stayeasy.reservation;

import com.stayeasy.reservation.client.AccommodationClient;
import com.stayeasy.reservation.dto.AccommodationDto;
import com.stayeasy.reservation.dto.RoomDto;
import com.stayeasy.reservation.entity.Reservation;
import com.stayeasy.reservation.repository.ReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Chacun n'accède qu'à ses réservations : deux voyageurs, deux propriétaires et un administrateur. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:resa;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=", "eureka.client.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false", "spring.jpa.show-sql=false"})
@AutoConfigureMockMvc
class ReservationAccessTest {

    private static final JwtRequestPostProcessor ANA = user("ana", "VOYAGEUR_ETUDIANT"), BOB = user("bob", "VOYAGEUR_ETUDIANT"),
            OWNER = user("owner", "PROPRIETAIRE"), OTHER_OWNER = user("other", "PROPRIETAIRE"), ADMIN = user("root", "ADMIN");

    @Autowired MockMvc mvc;
    @Autowired ReservationRepository repository;
    @MockBean AccommodationClient accommodations;
    @MockBean RabbitTemplate rabbit;
    private Long id;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        Reservation r = new Reservation();
        r.setRoomId(1L);
        r.setGuestId("ana");
        r.setGuestName("Ana");
        r.setOwnerId("owner");
        r.setCheckIn(LocalDate.of(2030, 1, 1));
        r.setCheckOut(LocalDate.of(2030, 1, 3));
        r.setTotalAmount(new BigDecimal("200"));
        id = repository.save(r).getId();
    }

    @Test
    void anotherTravellerCannotReadOrChangeTheReservation() throws Exception {
        call(HttpMethod.GET, "/user/ana", BOB).andExpect(status().isForbidden());
        call(HttpMethod.GET, "/" + id, BOB).andExpect(status().isForbidden());
        call(HttpMethod.PATCH, "/" + id + "/cancel", BOB).andExpect(status().isForbidden());
        call(HttpMethod.PUT, "/" + id, BOB).andExpect(status().isForbidden());
        call(HttpMethod.DELETE, "/" + id, BOB).andExpect(status().isForbidden());
        call(HttpMethod.GET, "", BOB).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void anotherOwnerSeesNothingAndCannotConfirm() throws Exception {
        call(HttpMethod.GET, "", OTHER_OWNER).andExpect(jsonPath("$.length()").value(0));
        call(HttpMethod.GET, "/" + id, OTHER_OWNER).andExpect(status().isForbidden());
        call(HttpMethod.PATCH, "/" + id + "/confirm", OTHER_OWNER).andExpect(status().isForbidden());
        call(HttpMethod.PATCH, "/" + id + "/confirm", ANA).andExpect(status().isForbidden());
    }

    @Test
    void theGuestTheOwnerAndTheAdminKeepTheirAccess() throws Exception {
        call(HttpMethod.GET, "/user/ana", ANA).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        call(HttpMethod.GET, "", OWNER).andExpect(jsonPath("$.length()").value(1));
        call(HttpMethod.GET, "", ADMIN).andExpect(jsonPath("$.length()").value(1));
        call(HttpMethod.GET, "/" + id, ADMIN).andExpect(status().isOk());
        RoomDto room = new RoomDto();
        room.setStatus("DISPONIBLE"); // une demande n'est acceptée que si la chambre est disponible
        when(accommodations.getRoom(1L)).thenReturn(room);
        call(HttpMethod.PATCH, "/" + id + "/confirm", OWNER).andExpect(status().isOk());
        call(HttpMethod.PATCH, "/" + id + "/cancel", ANA).andExpect(status().isOk());
    }

    @Test
    void theGuestAndTheOwnerOfANewReservationNeverComeFromTheRequest() throws Exception {
        RoomDto room = new RoomDto();
        room.setStatus("DISPONIBLE");
        room.setPrice(new BigDecimal("100"));
        room.setAccommodationId(5L);
        AccommodationDto home = new AccommodationDto();
        home.setOwnerId("owner");
        when(accommodations.getRoom(any())).thenReturn(room);
        when(accommodations.getAccommodation(any())).thenReturn(home);
        mvc.perform(request(HttpMethod.POST, "/api/reservations").with(BOB).contentType("application/json").content("""
                        {"roomId":9,"guestId":"ana","ownerId":"bob","checkIn":"2030-02-01","checkOut":"2030-02-03"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.guestId").value("bob")).andExpect(jsonPath("$.ownerId").value("owner"));
    }

    @Test
    void aTokenIsRequiredExceptForTheInternalAvailabilityQuestion() throws Exception {
        mvc.perform(request(HttpMethod.GET, "/api/reservations")).andExpect(status().isUnauthorized());
        mvc.perform(request(HttpMethod.GET, "/api/reservations/upcoming").param("roomIds", "1")).andExpect(status().isOk());
    }

    private ResultActions call(HttpMethod method, String path, JwtRequestPostProcessor user) throws Exception {
        return mvc.perform(request(method, "/api/reservations" + path).with(user).contentType("application/json")
                .content("{\"checkIn\":\"2030-01-01\",\"checkOut\":\"2030-01-05\"}"));
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(j -> j.subject(id)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
