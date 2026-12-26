package com.stayeasy.facturation.repository;

import com.stayeasy.facturation.entity.PromoCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PromoCodeRepository extends JpaRepository<PromoCode, Long> {

    Optional<PromoCode> findByCode(String code);

    boolean existsByCode(String code);

    /** Verrouille le code : deux applications simultanées passent l'une après l'autre et respectent le maximum. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PromoCode p WHERE p.code = :code")
    Optional<PromoCode> findByCodeForUpdate(@Param("code") String code);

    /** Factures qui occupent une utilisation. Une facture annulée ou supprimée la rend. */
    @Query("SELECT i.id FROM Invoice i WHERE i.promoCode = :code " +
            "AND i.status <> com.stayeasy.facturation.entity.InvoiceStatus.CANCELLED")
    List<Long> findInvoiceIdsUsing(@Param("code") String code);

    @Query("SELECT i.promoCode, COUNT(i) FROM Invoice i WHERE i.promoCode IS NOT NULL " +
            "AND i.status <> com.stayeasy.facturation.entity.InvoiceStatus.CANCELLED GROUP BY i.promoCode")
    List<Object[]> countUses();
}
