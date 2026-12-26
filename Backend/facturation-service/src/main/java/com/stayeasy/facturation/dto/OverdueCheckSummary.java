package com.stayeasy.facturation.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OverdueCheckSummary {
    private int cancelledCount;
    private int paidDetectedCount;
    private int emailsSentCount;
    private int errorCount;
}
