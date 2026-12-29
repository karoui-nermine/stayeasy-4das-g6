package com.stayeasy.colocation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/** Une chambre réservée pour le groupe. Statuts suivis chez reservation-service, facture et parts chez facturation-service. */
@Entity
@Table(name = "stay_reservation")
@Getter @Setter @NoArgsConstructor
public class StayReservation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "shared_stay_id", nullable = false)
    private Long sharedStayId;
    @Column(name = "reservation_id", nullable = false, unique = true)
    private Long reservationId;
    private String roomLabel;
    /** PENDING, CONFIRMED, REJECTED ou CANCELLED, comme dans reservation-service. */
    private String status;
    private String invoiceNumber;
    /** ISSUED, PAID ou CANCELLED, comme dans facturation-service. */
    private String invoiceStatus;
    private BigDecimal totalAmount;
    /** Part de chaque participant (identifiant -> montant), calculée par facturation-service. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "stay_reservation_share", joinColumns = @JoinColumn(name = "stay_reservation_id"))
    @MapKeyColumn(name = "user_id")
    @Column(name = "amount")
    private Map<String, BigDecimal> shares = new HashMap<>();

    public boolean isActive() {
        return "PENDING".equals(status) || "CONFIRMED".equals(status);
    }
}
