package com.stayeasy.notification;

import com.stayeasy.notification.client.UserClient;
import com.stayeasy.notification.entity.Notification;
import com.stayeasy.notification.repository.NotificationRepository;
import com.stayeasy.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Un événement → une notification par destinataire, message adapté au rôle, et chacun ne voit que les siennes. */
@SpringBootTest
@AutoConfigureMockMvc
class NotificationRecipientsTest {

    @Autowired private NotificationService service;
    @Autowired private NotificationRepository repository;
    @Autowired private MockMvc mockMvc;
    @MockBean private UserClient userClient;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }

    @Test
    void reservationConfirmedNotifiesClientAndOwnerWithDifferentMessages() {
        service.handleEvent("reservation.confirmed", Map.of(
                "eventId", "evt-1", "reservationId", 42, "roomId", 7,
                "guestId", "voyageur", "ownerId", "proprio", "technicianId", "tech"));

        Notification client = repository.findByRecipientIdOrderByCreatedAtDesc("voyageur").get(0);
        Notification owner = repository.findByRecipientIdOrderByCreatedAtDesc("proprio").get(0);

        assertThat(client.getRecipientRole()).isEqualTo("CLIENT");
        assertThat(client.getTitle()).isEqualTo("Réservation confirmée");
        assertThat(owner.getRecipientRole()).isEqualTo("PROPRIETAIRE");
        assertThat(owner.getTitle()).isEqualTo("Nouvelle réservation");
        assertThat(owner.getMessage()).isNotEqualTo(client.getMessage());
        // Le technicien n'est pas concerné par une réservation
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("tech")).isEmpty();
    }

    @Test
    void maintenanceAssignedGoesToTechnicianAndOwnerOnly() {
        service.handleEvent("maintenance.assigned", Map.of(
                "eventId", "evt-2", "maintenanceId", 12, "roomId", 7,
                "guestId", "voyageur", "ownerId", "proprio", "technicianId", "tech"));

        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("tech").get(0).getTitle())
                .isEqualTo("Intervention assignée");
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("proprio").get(0).getTitle())
                .isEqualTo("Technicien attribué");
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("voyageur")).isEmpty();
    }

    @Test
    void eachUserOnlySeesAndUpdatesHisOwnNotifications() throws Exception {
        service.handleEvent("maintenance.completed", Map.of(
                "eventId", "evt-3", "maintenanceId", 12, "roomId", 7,
                "guestId", "voyageur", "ownerId", "proprio", "technicianId", "tech"));
        Long ownerNotif = repository.findByRecipientIdOrderByCreatedAtDesc("proprio").get(0).getId();

        mockMvc.perform(get("/api/notifications").header("Authorization", bearer("tech", "EQUIPE_TECHNIQUE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[*].recipientId", everyItem(is("tech"))))
                .andExpect(jsonPath("$[0].title").value("Intervention clôturée"));

        mockMvc.perform(patch("/api/notifications/" + ownerNotif + "/read")
                        .header("Authorization", bearer("tech", "EQUIPE_TECHNIQUE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/notifications/" + ownerNotif + "/read")
                        .header("Authorization", bearer("proprio", "PROPRIETAIRE")))
                .andExpect(status().isOk());
    }

    /** Jeton de test au format JWT (la signature est vérifiée par la Gateway, pas par MS6). */
    private static String bearer(String username, String role) {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String payload = "{\"sub\":\"id-" + username + "\",\"preferred_username\":\"" + username
                + "\",\"realm_access\":{\"roles\":[\"" + role + "\"]}}";
        return "Bearer " + enc.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + enc.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".sig";
    }
}
