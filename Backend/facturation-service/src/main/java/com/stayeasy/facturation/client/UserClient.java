package com.stayeasy.facturation.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

/** Client OpenFeign résolu via Eureka vers user-service. */
@FeignClient(name = "user")
public interface UserClient {

    @GetMapping("/api/users/keycloak/{keycloakId}")
    Map<String, Object> findByKeycloakId(@PathVariable("keycloakId") String keycloakId);
}
