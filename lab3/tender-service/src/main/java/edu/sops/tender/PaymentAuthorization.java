package edu.sops.tender;

import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.time.Clock;

@Service
public class PaymentAuthorization {
    private final PaymentGrantRepository grants;
    private final Clock clock;
    @Autowired public PaymentAuthorization(PaymentGrantRepository grants) { this(grants, Clock.systemUTC()); }
    PaymentAuthorization(PaymentGrantRepository grants, Clock clock) { this.grants=grants; this.clock=clock; }
    public void require(String token, String method, String organization) {
        if (token == null || token.isBlank()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Payment authorization required");
        boolean allowed=grants.findByToken(token).filter(g -> g.permits(method, organization, clock.instant())).isPresent();
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid, unconfirmed, expired, or wrong-method token");
    }
}
