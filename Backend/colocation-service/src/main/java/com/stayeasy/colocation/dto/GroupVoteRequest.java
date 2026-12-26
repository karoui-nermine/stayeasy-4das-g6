package com.stayeasy.colocation.dto;

import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Data
public class GroupVoteRequest {
    @NotNull
    private Long sharedStayId;
    @NotBlank
    @Size(max = 160)
    private String title;
    @NotNull
    @Future
    private LocalDateTime deadline;
    @NotEmpty
    @Size(min = 2, max = 20)
    private List<@NotBlank @Size(max = 120) String> options;
}
