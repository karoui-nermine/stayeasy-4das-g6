package com.stayeasy.facturation.repository;

import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    Optional<Invoice> findByReservationId(Long reservationId);

    boolean existsByReservationId(Long reservationId);

    boolean existsByInvoiceNumber(String invoiceNumber);

    List<Invoice> findByUserId(String userId);

    List<Invoice> findByOwnerId(String ownerId);

    List<Invoice> findByStatus(InvoiceStatus status);
}
