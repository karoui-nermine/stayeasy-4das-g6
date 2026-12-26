package com.stayeasy.facturation.dto;

import com.stayeasy.facturation.entity.LineType;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class InvoiceLineResponse {
    private Long id;
    private Long invoiceId;
    private LineType lineType;
    private String description;
    private Integer quantity;
    private BigDecimal unitPrice;
    private BigDecimal lineTotal;
}
