package com.stayeasy.notification;

import com.stayeasy.notification.client.UserClient;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.entity.Notification;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

    @Test
    void anAdministratorCorrectsAnUnreadNotification() throws Exception {
        Long id = saved("1");
        String body = "{\"title\":\"Nouveau titre\",\"message\":\"Nouveau texte\"}";

        mockMvc.perform(put("/api/notifications/" + id).header("Authorization", token("1", "VOYAGEUR_ETUDIANT"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/notifications/" + id).header("Authorization", token("9", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Nouveau titre"));

        mockMvc.perform(patch("/api/notifications/" + id + "/read").header("Authorization", token("1", "VOYAGEUR_ETUDIANT")))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/notifications/" + id).header("Authorization", token("9", "ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        mockMvc.perform(delete("/api/notifications/" + id).header("Authorization", token("1", "VOYAGEUR_ETUDIANT")))
                .andExpect(status().isNoContent());
    }

    @Test
    void errorsFollowProblemDetails() throws Exception {
        mockMvc.perform(get("/api/notifications/999999")).andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.instance").value("/api/notifications/999999"));
        mockMvc.perform(put("/api/notifications/1").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("title")));
        mockMvc.perform(get("/api/notifications/abc")).andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void theDocumentationDescribesTokenAndErrorCodes() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/notifications/{id}'].put.responses['409'].$ref").value("#/components/responses/Conflit"))
                .andExpect(jsonPath("$.paths['/api/notifications/{id}'].put.responses['200'].content").exists());
    }

    private Long saved(String recipientId) {
        Notification n = new Notification();
        n.setRecipientId(recipientId);
        n.setType("SYSTEM");
        n.setTitle("Titre");
        n.setMessage("Texte");
        return repository.save(n).getId();
    }

    /** Jeton de test : le service lit seulement son contenu, la signature est vérifiée par la Gateway. */
    private static String token(String sub, String role) {
        String claims = "{\"sub\":\"" + sub + "\",\"resource_access\":{\"apiGateway\":{\"roles\":[\"" + role + "\"]}}}";
        return "Bearer e30." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(claims.getBytes()) + ".x";
    }
}
