package com.stayeasy.colocation.client;

import com.stayeasy.colocation.dto.UserProfileDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "user-profile", url = "${USER_SERVICE_URL:http://localhost:8087}")
public interface UserProfileClient {
    @GetMapping("/api/users/{id}")
    UserProfileDto getUser(@PathVariable("id") String id,
                           @RequestHeader("X-Internal-Service-Token") String internalToken);
}
