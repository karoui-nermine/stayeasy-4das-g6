package com.stayeasy.notification;

import com.stayeasy.notification.client.UserClient;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.entity.Notification;
import com.stayeasy.notification.entity.NotificationStatus;
import com.stayeasy.notification.repository.NotificationRepository;
import com.stayeasy.notification.service.NotificationService;
import feign.FeignException;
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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
    void newDatesAndInvoiceEventsReachTheRightPeople() {
        service.handleEvent("reservation.updated", Map.of("eventId", "evt-upd", "reservationId", 42, "roomId", 7,
                "userId", "voyageur", "ownerId", "proprio", "checkIn", "2030-01-02", "checkOut", "2030-01-05"));
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("proprio").get(0).getMessage()).contains("du 02/01/2030 au 05/01/2030");

        service.handleEvent("invoice.created", Map.of("eventId", "evt-inv", "reservationId", 42, "invoiceNumber", "INV-1",
                "totalAmount", 190.4, "currency", "TND", "userId", "v2"));
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("v2").get(0).getMessage()).contains("INV-1 de 190.4 TND");

        service.handleEvent("invoice.failed", Map.of("eventId", "evt-fail", "reservationId", 42, "invoiceNumber", "INV-1", "userId", "v3", "ownerId", "p3"));
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("v3").get(0).getTitle()).isEqualTo("Facture non payée");
        service.handleEvent("invoice.cancelled", Map.of("eventId", "evt-can", "invoiceNumber", "INV-1", "userId", "v4", "ownerId", "p4"));
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("p4").get(0).getMessage()).isEqualTo("La facture INV-1 est annulée.");
    }

    /** Le propriétaire ne doit pas lire « annulée par le voyageur » quand c'est la facture qui est en cause. */
    @Test
    void aCancellationCausedByTheInvoiceSaysSo() {
        service.handleEvent("reservation.cancelled", Map.of("eventId", "evt-c", "reservationId", 42, "roomId", 7,
                "userId", "voyageur", "ownerId", "proprio", "status", "CANCELLED", "cancelReason", "INVOICE_CANCELLED"));
        Notification owner = repository.findByRecipientIdOrderByCreatedAtDesc("proprio").get(0);
        assertThat(owner.getTitle()).isEqualTo("Réservation annulée");
        assertThat(owner.getMessage()).contains("sa facture a été annulée");
    }

    /** Séjour partagé : le créateur et chaque participant sont prévenus, une seule fois chacun. */
    @Test
    void aStayEventReachesTheOrganizerAndEveryMember() {
        service.handleEvent("colocation.activity-added", Map.of("eventId", "evt-act", "title", "Week-end", "subject", "Randonnée",
                "organizerId", "chef", "memberIds", java.util.List.of("sami", "lea")));
        for (String id : java.util.List.of("chef", "sami", "lea")) {
            assertThat(repository.findByRecipientIdOrderByCreatedAtDesc(id)).singleElement()
                    .satisfies(n -> assertThat(n.getMessage()).contains("Randonnée", "Week-end"));
        }
    }

    /** Le nouveau participant et les autres ne lisent pas la même phrase, et chacun voit sa propre part. */
    @Test
    void joiningAndPayingTellEachPersonTheirOwnMessage() {
        service.handleEvent("colocation.joined", Map.of("eventId", "evt-join", "title", "Week-end", "userId", "sami", "actorName", "Sami",
                "organizerId", "chef", "memberIds", java.util.List.of("sami", "lea")));
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("sami")).singleElement()
                .satisfies(n -> assertThat(n.getMessage()).startsWith("Vous avez rejoint"));
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("lea").get(0).getMessage()).startsWith("Sami a rejoint");

        service.handleEvent("colocation.billing-paid", Map.of("eventId", "evt-paid", "title", "Week-end", "subject", "Chambre 1",
                "memberIds", java.util.List.of("sami", "lea"), "shares", Map.of("sami", 40.5, "lea", 41)));
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("sami").get(0).getMessage()).contains("40.5 TND");
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("lea").get(0).getMessage()).contains("41 TND");
    }

    @Test
    void reservationRequestedNotifiesClientAndOwner() {
        service.handleEvent("reservation.requested", Map.of(
                "eventId", "evt-0", "reservationId", 42, "roomId", 7,
                "userId", "voyageur", "ownerId", "proprio"));

        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("voyageur").get(0).getTitle())
                .isEqualTo("Réservation enregistrée");
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("proprio").get(0).getTitle())
                .isEqualTo("Nouvelle demande de réservation");
    }

    /** Refus du propriétaire : le voyageur reçoit la raison, et personne ne lit « annulée par le voyageur ». */
    @Test
    void aRefusalTellsOnlyTheGuestWithTheReason() {
        service.handleEvent("reservation.cancelled", Map.of("eventId", "evt-refus", "reservationId", 42, "roomId", 7,
                "userId", "voyageur", "ownerId", "proprio", "status", "REJECTED", "rejectionReason", "Travaux"));
        Notification client = repository.findByRecipientIdOrderByCreatedAtDesc("voyageur").get(0);
        assertThat(client.getTitle()).isEqualTo("Demande de réservation refusée");
        assertThat(client.getMessage()).contains("Travaux");
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("proprio")).isEmpty();
    }

    @Test
    void retryAsksUserServiceAgainWhenEmailWasMissing() {
        when(userClient.getUserProfile(11L)).thenThrow(mock(FeignException.NotFound.class));
        service.handleEvent("reservation.confirmed", Map.of("eventId", "evt-5", "reservationId", 2, "userId", "11"));
        Notification failed = repository.findByRecipientIdOrderByCreatedAtDesc("11").get(0);
        assertThat(failed.getStatus()).isEqualTo(NotificationStatus.FAILED);

        UserRecipientDto user = new UserRecipientDto();
        user.setEmail("voyageur@example.com");
        doReturn(user).when(userClient).getUserProfile(11L);
        service.retry(failed.getId());

        Notification sent = repository.findById(failed.getId()).orElseThrow();
        assertThat(sent.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(sent.getRecipientEmail()).isEqualTo("voyageur@example.com");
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

    /** Le propriétaire signale lui-même l'incident : il est prévenu à chaque étape, une seule fois. */
    @Test
    void ownerWhoReportsAnIncidentIsNotifiedOnceAtEachStep() {
        for (String step : new String[]{"created", "assigned", "completed"}) {
            service.handleEvent("maintenance." + step, Map.of("eventId", "evt-own-" + step,
                    "maintenanceId", 31, "roomId", 7, "userId", "hote", "ownerId", "hote", "technicianId", "reparateur"));
        }
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("hote"))
                .extracting("title")
                .containsExactlyInAnyOrder("Signalement enregistré", "Technicien attribué", "Intervention terminée");
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("reparateur")).hasSize(3);
    }

    @Test
    void ownerIsNotifiedAboutHisAccommodations() {
        for (String key : new String[]{"accommodation.created", "accommodation.updated", "room.created", "accommodation.deleted"}) {
            service.handleEvent(key, Map.of("eventId", "evt-" + key, "accommodationId", 4,
                    "name", "Dar Jasmin", "number", "12", "ownerId", "hebergeur"));
        }
        assertThat(repository.findByRecipientIdOrderByCreatedAtDesc("hebergeur"))
                .allMatch(n -> "ACCOMMODATION".equals(n.getType()) && n.getMessage().contains("Dar Jasmin"))
                .extracting("title")
                .containsExactlyInAnyOrder("Hébergement ajouté", "Hébergement modifié", "Chambre ajoutée", "Hébergement supprimé");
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

    @Test
    void onlyTheRecipientCanDeleteANotification() throws Exception {
        service.handleEvent("maintenance.completed", Map.of(
                "eventId", "evt-4", "maintenanceId", 12, "roomId", 7,
                "guestId", "voyageur", "ownerId", "proprio", "technicianId", "tech"));
        Long ownerNotif = repository.findByRecipientIdOrderByCreatedAtDesc("proprio").get(0).getId();
        long before = repository.count();
        String url = "/api/notifications/" + ownerNotif;

        mockMvc.perform(delete(url).header("Authorization", bearer("tech", "EQUIPE_TECHNIQUE")))
                .andExpect(status().isForbidden());
        assertThat(repository.existsById(ownerNotif)).isTrue();

        mockMvc.perform(delete(url).header("Authorization", bearer("proprio", "PROPRIETAIRE")))
                .andExpect(status().isNoContent());
        assertThat(repository.existsById(ownerNotif)).isFalse();
        assertThat(repository.count()).isEqualTo(before - 1);

        mockMvc.perform(delete(url).header("Authorization", bearer("proprio", "PROPRIETAIRE")))
                .andExpect(status().isNotFound());
    }

    /** Jeton de test au format JWT (la signature est vérifiée par la Gateway, pas par MS6). */
    private static String bearer(String username, String role) {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String payload = "{\"sub\":\"id-" + username + "\",\"preferred_username\":\"" + username
                + "\",\"resource_access\":{\"apiGateway\":{\"roles\":[\"" + role + "\"]}}}";
        return "Bearer " + enc.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + enc.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".sig";
    }
}
