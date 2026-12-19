package com.stayeasy.notification.client;

import com.stayeasy.notification.dto.UserRecipientDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** Client OpenFeign synchrone vers le microservice User (MS7). */
@FeignClient(name = "user", url = "${clients.user.url:}", configuration = UserClientConfiguration.class)
public interface UserClient {

    @GetMapping("/api/users/{id}/profil")
    UserRecipientDto getUserProfile(@PathVariable("id") Long id);

    @GetMapping("/api/users/keycloak/{keycloakId}")
    UserRecipientDto getByKeycloakId(@PathVariable("keycloakId") String keycloakId);
}
