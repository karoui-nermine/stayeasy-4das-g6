package com.stayeasy.colocation.client;

import com.stayeasy.colocation.dto.UserProfileDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

/** User est trouvé par son nom dans Eureka, sans adresse fixe. */
@FeignClient(name = "user")
public interface UserProfileClient {
    @GetMapping("/api/users/{id}")
    UserProfileDto getUser(@PathVariable("id") String id,
                           @RequestHeader("X-Internal-Service-Token") String internalToken);
}
