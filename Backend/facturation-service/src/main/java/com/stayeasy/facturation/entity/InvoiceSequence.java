package com.stayeasy.facturation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "invoice_sequence")
@Getter
@Setter
@NoArgsConstructor
public class InvoiceSequence {

    @Id
    @Column(name = "seq_year")
    private Integer year;

    @Column(name = "next_value", nullable = false)
    private Long nextValue = 1L;

    public InvoiceSequence(Integer year, Long nextValue) {
        this.year = year;
        this.nextValue = nextValue;
    }
}
