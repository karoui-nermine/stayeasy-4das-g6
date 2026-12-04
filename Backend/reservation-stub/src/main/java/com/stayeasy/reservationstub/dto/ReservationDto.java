package com.stayeasy.reservationstub.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReservationDto {
    private Long id;
    private Long roomId;
    private String roomLabel;
    private String guestId;
    private String userId;
    private String guestName;
    private String ownerId;
    private LocalDate checkIn;
    private LocalDate checkOut;
    private Long nights;
    private BigDecimal nightlyPrice;
    private BigDecimal totalAmount;
    private String currency;
    private String status;
    private LocalDateTime expiresAt;
}
