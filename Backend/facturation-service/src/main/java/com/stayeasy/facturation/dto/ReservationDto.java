package com.stayeasy.facturation.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class ReservationDto {
    private Long id;
    private Long roomId;
    private String roomLabel;
    private String guestId;
    private String userId;
    private String guestName;
    private String guestEmail;
    private String customerEmail;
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
