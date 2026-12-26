package com.stayeasy.facturation.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

/** Client OpenFeign résolu via Eureka vers user-service, avec le jeton interne attendu par ce service. */
@FeignClient(name = "user", configuration = UserClientConfiguration.class)
public interface UserClient {

    @GetMapping("/api/users/{id}")
    Map<String, Object> findById(@PathVariable("id") Long id);
}
