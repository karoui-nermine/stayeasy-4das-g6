package com.stayeasy.facturation.entity;

/** Statuts possibles d'une facture. */
// Transitions autorisées : ISSUED -> PAID ou ISSUED -> CANCELLED
public enum InvoiceStatus {
    ISSUED,
    PAID,
    CANCELLED
}
