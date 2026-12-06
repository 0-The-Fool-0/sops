package edu.sops.tender;
import org.springframework.stereotype.Service;
import java.time.Instant;
/** Integration seam: call only after the real payment service notification has been verified. */
@Service
public class ConfirmedPaymentRecorder {
    private final PaymentGrantRepository grants;
    public ConfirmedPaymentRecorder(PaymentGrantRepository grants) { this.grants=grants; }
    public void recordConfirmed(String token, String method, String organization, Instant from, Instant to) {
        if (token == null || token.isBlank() || from == null || to == null || to.isBefore(from)) throw new IllegalArgumentException("Invalid confirmed grant");
        if (!method.equals("createTender") && !method.equals("updateTender")) throw new IllegalArgumentException("Method is not paid");
        grants.save(new PaymentGrantEntity(token, method, organization, from, to));
    }
}
