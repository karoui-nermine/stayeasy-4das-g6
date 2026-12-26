package com.stayeasy.facturation.dto;

import com.stayeasy.facturation.entity.InvoiceStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceStatsResponse {
    private Map<InvoiceStatus, Long> countByStatus;
    private BigDecimal totalBilled;
    private BigDecimal totalPaid;
    private BigDecimal totalUnpaid;
    private List<MonthlyStat> totalByMonth;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MonthlyStat {
        private int year;
        private int month;
        private BigDecimal totalAmount;
        private long count;
    }
}
