package edu.sops.tender;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PaymentGrantRepository extends JpaRepository<PaymentGrantEntity, String> {
    Optional<PaymentGrantEntity> findByToken(String token);
}
