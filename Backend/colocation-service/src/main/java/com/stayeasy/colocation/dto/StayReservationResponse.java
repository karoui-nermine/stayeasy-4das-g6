package com.stayeasy.colocation.dto;

import java.math.BigDecimal;
import java.util.List;

public record StayReservationResponse(Long reservationId, String roomLabel, String status, String invoiceNumber,
                                      String invoiceStatus, BigDecimal totalAmount, List<Share> shares) {
    public record Share(String userId, BigDecimal amount) {
    }
}
