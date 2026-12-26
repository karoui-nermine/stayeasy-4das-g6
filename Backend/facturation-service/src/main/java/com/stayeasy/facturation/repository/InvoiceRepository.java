package com.stayeasy.facturation.repository;

import com.stayeasy.facturation.dto.InvoiceFacts;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

// Requêtes Spring Data JPA et agrégations pour la gestion des factures
public interface InvoiceRepository extends JpaRepository<Invoice, Long>, JpaSpecificationExecutor<Invoice> {

    Optional<Invoice> findByReservationId(Long reservationId);

    Optional<Invoice> findByIdempotencyKey(String idempotencyKey);

    Optional<Invoice> findByGatewayPaymentRef(String gatewayPaymentRef);

    List<Invoice> findByStatusAndDueDateBefore(InvoiceStatus status, LocalDateTime cutoff);

    @Query("SELECT i FROM Invoice i WHERE i.status = com.stayeasy.facturation.entity.InvoiceStatus.CANCELLED " +
            "AND i.cancelReason = 'NON_PAYEE' " +
            "AND i.customerEmail IS NOT NULL AND i.customerEmail <> '' " +
            "AND i.cancellationMailSentAt IS NULL " +
            "AND i.cancellationMailAttempts < 3")
    List<Invoice> findCancelledPendingEmail();

    boolean existsByReservationId(Long reservationId);

    boolean existsByInvoiceNumber(String invoiceNumber);

    List<Invoice> findByUserId(String userId);

    List<Invoice> findByOwnerId(String ownerId);

    List<Invoice> findByStatus(InvoiceStatus status);

    /** Toutes les factures, réduites aux champs utiles aux statistiques. */
    @Query("SELECT new com.stayeasy.facturation.dto.InvoiceFacts(i.id, i.invoiceNumber, i.reservationId, i.userId, " +
            "i.ownerId, i.customerName, i.customerEmail, i.status, i.totalAmount, i.createdAt) FROM Invoice i")
    List<InvoiceFacts> findAllFacts();

    @Query("SELECT i.status, COUNT(i) FROM Invoice i " +
            "WHERE (:ownerId IS NULL OR i.ownerId = :ownerId) " +
            "AND i.createdAt >= :fromDate " +
            "AND i.createdAt <= :toDate " +
            "GROUP BY i.status")
    List<Object[]> countByStatusFiltered(@Param("ownerId") String ownerId,
                                         @Param("fromDate") LocalDateTime fromDate,
                                         @Param("toDate") LocalDateTime toDate);

    @Query("SELECT " +
            "COALESCE(SUM(CASE WHEN i.status <> com.stayeasy.facturation.entity.InvoiceStatus.CANCELLED THEN i.totalAmount ELSE 0 END), 0), " +
            "COALESCE(SUM(CASE WHEN i.status = com.stayeasy.facturation.entity.InvoiceStatus.PAID THEN i.totalAmount ELSE 0 END), 0), " +
            "COALESCE(SUM(CASE WHEN i.status = com.stayeasy.facturation.entity.InvoiceStatus.ISSUED THEN i.totalAmount ELSE 0 END), 0) " +
            "FROM Invoice i " +
            "WHERE (:ownerId IS NULL OR i.ownerId = :ownerId) " +
            "AND i.createdAt >= :fromDate " +
            "AND i.createdAt <= :toDate")
    Object[] sumAmountsFiltered(@Param("ownerId") String ownerId,
                                @Param("fromDate") LocalDateTime fromDate,
                                @Param("toDate") LocalDateTime toDate);

    @Query("SELECT YEAR(i.createdAt), MONTH(i.createdAt), COALESCE(SUM(i.totalAmount), 0), COUNT(i) " +
            "FROM Invoice i " +
            "WHERE i.status <> com.stayeasy.facturation.entity.InvoiceStatus.CANCELLED " +
            "AND (:ownerId IS NULL OR i.ownerId = :ownerId) " +
            "AND i.createdAt >= :fromDate " +
            "AND i.createdAt <= :toDate " +
            "GROUP BY YEAR(i.createdAt), MONTH(i.createdAt) " +
            "ORDER BY YEAR(i.createdAt) ASC, MONTH(i.createdAt) ASC")
    List<Object[]> sumByMonthFiltered(@Param("ownerId") String ownerId,
                                      @Param("fromDate") LocalDateTime fromDate,
                                      @Param("toDate") LocalDateTime toDate);
}
