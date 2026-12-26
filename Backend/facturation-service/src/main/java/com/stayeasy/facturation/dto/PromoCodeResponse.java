package com.stayeasy.facturation.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PromoCodeResponse(String code, BigDecimal discountPercent, BigDecimal discountAmount, LocalDate startDate,
                                LocalDate endDate, Integer maxUses, long uses, boolean active, State state) {

    public enum State { ACTIVE, DISABLED, NOT_STARTED, EXPIRED, EXHAUSTED }
}
