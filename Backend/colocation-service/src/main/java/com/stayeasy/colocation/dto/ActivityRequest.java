package com.stayeasy.colocation.dto;

import lombok.Data;
import java.time.LocalDateTime;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Data
public class ActivityRequest {
    @NotNull
    private Long sharedStayId;
    @NotBlank
    private String title;
    @NotNull
    private LocalDateTime activityDate;
    private String location;
}
