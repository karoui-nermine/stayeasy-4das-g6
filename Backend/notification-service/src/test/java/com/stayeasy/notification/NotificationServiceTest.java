package com.stayeasy.notification;

import com.stayeasy.notification.client.UserClient;
import com.stayeasy.notification.dto.NotificationResponse;
import com.stayeasy.notification.dto.SendNotificationRequest;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.entity.NotificationStatus;
import com.stayeasy.notification.repository.NotificationRepository;
import com.stayeasy.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest
class NotificationServiceTest {

    @Autowired
    private NotificationService service;

    @Autowired
    private NotificationRepository repository;

    @MockBean
    private UserClient userClient;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }

    @Test
    void openFeignScenarioFetchesRecipientAndMarksSent() {
        UserRecipientDto user = new UserRecipientDto();
        user.setId(1L);
        user.setPrenom("Karim");
        user.setNom("Ben Ali");
        user.setEmail("karim@stayeasy.tn");
        user.setPreferredChannel("EMAIL");
        when(userClient.getUserProfile(1L)).thenReturn(user);

        SendNotificationRequest req = new SendNotificationRequest();
        req.setRecipientId("1");
        req.setType("RESERVATION");
        req.setTitle("Confirmation");
        req.setMessage("Votre séjour est validé.");

        NotificationResponse res = service.sendWithUserLookup(req);

        assertThat(res.getId()).isNotNull();
        assertThat(res.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(res.getRecipientEmail()).isEqualTo("karim@stayeasy.tn");
        assertThat(res.getChannel()).isEqualTo("EMAIL");
        assertThat(res.getMessage()).contains("Karim Ben Ali");
        assertThat(res.getSentAt()).isNotNull();
    }

    @Test
    void rabbitEventCreatesNotificationAndDeduplicates() {
        UserRecipientDto user = new UserRecipientDto();
        user.setId(2L);
        user.setEmail("salma@stayeasy.tn");
        user.setPreferredChannel("EMAIL");
        when(userClient.getUserProfile(2L)).thenReturn(user);

        Map<String, Object> payload = Map.of(
                "eventId", "evt-100",
                "userId", "2",
                "reservationId", 42
        );

        service.handleEvent("reservation.confirmed", payload);
        service.handleEvent("reservation.confirmed", payload);

        var all = repository.findByRecipientIdOrderByCreatedAtDesc("2");
        assertThat(all).hasSize(1);
        assertThat(all.get(0).getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(all.get(0).getEventId()).isEqualTo("evt-100");
        assertThat(all.get(0).getTitle()).isEqualTo("Réservation confirmée");
    }
}
