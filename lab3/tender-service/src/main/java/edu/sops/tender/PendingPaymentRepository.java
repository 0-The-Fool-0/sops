package edu.sops.tender;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface PendingPaymentRepository extends JpaRepository<PendingPayment, String> {
    @Modifying
    @Query("delete from PendingPayment p where p.expiresAt < :now")
    void discardExpired(Instant now);

    @Modifying
    @Query("delete from PendingPayment p where p.fingerprint = :fingerprint and p.expiresAt >= :now")
    int consume(String fingerprint, Instant now);
}
