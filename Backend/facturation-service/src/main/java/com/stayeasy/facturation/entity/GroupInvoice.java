package com.stayeasy.facturation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** Facture de groupe : les participants entre qui la facture de cette réservation est partagée. */
@Entity
@Table(name = "group_invoice")
@Getter
@Setter
@NoArgsConstructor
public class GroupInvoice {
    @Id
    @Column(name = "reservation_id")
    private Long reservationId;
    @Column(name = "shared_stay_id", nullable = false)
    private Long sharedStayId;
    /** Celui qui a réservé et qui paie la facture ; il prend les centimes restants. */
    @Column(name = "organizer_id", nullable = false)
    private String organizerId;
    /** Tout le groupe, organisateur compris. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "group_invoice_member", joinColumns = @JoinColumn(name = "reservation_id"))
    @Column(name = "user_id", nullable = false)
    private List<String> memberIds = new ArrayList<>();
}
