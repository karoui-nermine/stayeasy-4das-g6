package com.stayeasy.notification;

import com.stayeasy.notification.client.UserClient;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NotificationRepository repository;

    @MockBean
    private UserClient userClient;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }

    @Test
    void listAndSendThroughController() throws Exception {
        UserRecipientDto user = new UserRecipientDto();
        user.setId(5L);
        user.setPrenom("Lina");
        user.setNom("Kazdaghli");
        user.setEmail("lina@stayeasy.tn");
        user.setPreferredChannel("EMAIL");
        when(userClient.getUserProfile(5L)).thenReturn(user);

        mockMvc.perform(post("/api/notifications/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "5",
                                  "type": "MAINTENANCE",
                                  "title": "Chambre prête",
                                  "message": "La maintenance est terminée."
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.recipientEmail").value("lina@stayeasy.tn"));

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Chambre prête"))
                .andExpect(jsonPath("$[0].status").value("SENT"));
    }
}
