package com.stayeasy.accommodation;

import com.stayeasy.accommodation.client.ReservationClient;
import com.stayeasy.accommodation.entity.Accommodation;
import com.stayeasy.accommodation.entity.Room;
import com.stayeasy.accommodation.repository.AccommodationRepository;
import com.stayeasy.accommodation.repository.RoomRepository;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Seul le propriétaire d'un logement, ou l'administrateur, le modifie, chambres comprises. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:acc;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=", "eureka.client.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false", "internal.api-token=jeton-de-test"})
@AutoConfigureMockMvc
class AccommodationAccessTest {

    private static final JwtRequestPostProcessor ANA = user("ana", "PROPRIETAIRE"), BOB = user("bob", "PROPRIETAIRE"),
            GUEST = user("ana", "VOYAGEUR_ETUDIANT"), ADMIN = user("root", "ADMIN");

    @Autowired MockMvc mvc;
    @Autowired AccommodationRepository accommodations;
    @Autowired RoomRepository rooms;
    @MockBean ReservationClient reservations;
    @MockBean RabbitTemplate rabbit;
    private Long anaHome, bobHome, anaRoom;

    @BeforeEach
    void setUp() {
        rooms.deleteAll();
        accommodations.deleteAll();
        anaHome = home("ana");
        bobHome = home("bob");
        Room room = new Room();
        room.setNumber("1");
        room.setAccommodationId(anaHome);
        anaRoom = rooms.save(room).getId();
    }

    @Test
    void anotherOwnerCannotChangeTheAccommodationNorItsRooms() throws Exception {
        call(HttpMethod.PUT, "/accommodations/" + anaHome, homeBody("bob"), BOB).andExpect(status().isForbidden());
        call(HttpMethod.DELETE, "/accommodations/" + anaHome, "", BOB).andExpect(status().isForbidden());
        call(HttpMethod.POST, "/accommodations/" + anaHome + "/rooms", roomBody(anaHome), BOB).andExpect(status().isForbidden());
        call(HttpMethod.POST, "/rooms", roomBody(anaHome), BOB).andExpect(status().isForbidden());
        call(HttpMethod.PUT, "/rooms/" + anaRoom, roomBody(anaHome), BOB).andExpect(status().isForbidden());
        call(HttpMethod.PUT, "/rooms/" + anaRoom, roomBody(bobHome), BOB).andExpect(status().isForbidden()); // la prendre
        call(HttpMethod.PUT, "/rooms/" + anaRoom + "/status", "{\"status\":\"HORS_SERVICE\"}", BOB).andExpect(status().isForbidden());
        call(HttpMethod.DELETE, "/rooms/" + anaRoom, "", BOB).andExpect(status().isForbidden());
        call(HttpMethod.PUT, "/accommodations/" + anaHome, homeBody("ana"), GUEST).andExpect(status().isForbidden());
    }

    @Test
    void theOwnerAndTheAdminManageIt() throws Exception {
        call(HttpMethod.PUT, "/rooms/" + anaRoom, roomBody(anaHome), ANA).andExpect(status().isOk());
        call(HttpMethod.PUT, "/rooms/" + anaRoom + "/status", "{\"status\":\"OCCUPEE\"}", ANA).andExpect(status().isOk());
        call(HttpMethod.PUT, "/accommodations/" + anaHome, homeBody("ana"), ADMIN).andExpect(status().isOk());
        call(HttpMethod.DELETE, "/rooms/" + anaRoom, "", ANA).andExpect(status().isNoContent());
        call(HttpMethod.DELETE, "/accommodations/" + anaHome, "", ANA).andExpect(status().isNoContent());
    }

    @Test
    void theOwnerComesFromTheTokenNotFromTheForm() throws Exception {
        call(HttpMethod.POST, "/accommodations", homeBody("bob"), ANA).andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerId").value("ana"));
        call(HttpMethod.PUT, "/accommodations/" + anaHome, homeBody("bob"), ANA).andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value("ana"));
    }

    @Test
    void readingStaysOpenAndOnlyTheInternalTokenChangesARoomStatus() throws Exception {
        mvc.perform(request(HttpMethod.GET, "/api/rooms/" + anaRoom)).andExpect(status().isOk());
        mvc.perform(statusCall()).andExpect(status().isForbidden());
        mvc.perform(statusCall().header("X-Internal-Service-Token", "faux")).andExpect(status().isForbidden());
        mvc.perform(statusCall().header("X-Internal-Service-Token", "jeton-de-test")).andExpect(status().isOk());
        // Depuis la Gateway, il y a toujours un jeton d'utilisateur : l'en-tête interne ne donne aucun droit.
        mvc.perform(statusCall().header("X-Internal-Service-Token", "jeton-de-test").header("Authorization", "Bearer x"))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder statusCall() {
        return request(HttpMethod.PUT, "/api/rooms/" + anaRoom + "/status").contentType("application/json")
                .content("{\"status\":\"EN_MAINTENANCE\"}");
    }

    private Long home(String owner) {
        Accommodation a = new Accommodation();
        a.setName("Dar " + owner);
        a.setOwnerId(owner);
        return accommodations.save(a).getId();
    }

    private static String homeBody(String owner) {
        return """
                {"name":"Dar","address":"rue","city":"Tunis","type":"Villa","maxCapacity":2,"pricePerNight":%s,"ownerId":"%s"}"""
                .formatted(BigDecimal.TEN, owner);
    }

    private static String roomBody(Long home) {
        return """
                {"number":"2","type":"Double","capacity":2,"price":100,"accommodationId":%d}""".formatted(home);
    }

    private ResultActions call(HttpMethod method, String path, String body, JwtRequestPostProcessor user) throws Exception {
        return mvc.perform(request(method, "/api" + path).with(user).contentType("application/json").content(body));
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(j -> j.subject(id)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
