package com.stayeasy.facturation.repository;

import com.stayeasy.facturation.entity.InvoiceLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

// Requêtes Spring Data JPA pour les lignes de facture
public interface InvoiceLineRepository extends JpaRepository<InvoiceLine, Long> {

    List<InvoiceLine> findByInvoiceIdOrderByIdAsc(Long invoiceId);

    Optional<InvoiceLine> findByIdAndInvoiceId(Long id, Long invoiceId);
}
