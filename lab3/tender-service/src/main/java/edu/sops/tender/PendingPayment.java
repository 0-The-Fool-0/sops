package edu.sops.tender;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(indexes = @Index(columnList = "expires_at"))
class PendingPayment {
    @Id
    private String fingerprint;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected PendingPayment() {}

    PendingPayment(String fingerprint, Instant expiresAt) {
        this.fingerprint = fingerprint;
        this.expiresAt = expiresAt;
    }
}
