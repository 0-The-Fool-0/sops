package edu.sops.tender;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(path = "/internal", consumes = MediaType.APPLICATION_JSON_VALUE)
public class PaymentConfirmationController {
    private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{32}");
    private static final Set<String> METHODS = Set.of("createTender", "updateTender");
    private static final Duration RECEIPT_WINDOW = Duration.ofHours(24);
    private final PendingPaymentRepository pending;
    private final PaymentGrantRepository grants;
    private final ConfirmedPaymentRecorder recorder;
    private final String secret;
    private final ZoneId paymentZone;

    public record Notice(String token, String methodName, LocalDateTime validFrom, LocalDateTime validTo) {}
    public record Receipt(String firmId, String serviceName, Notice notice) {}

    PaymentConfirmationController(PendingPaymentRepository pending, PaymentGrantRepository grants,
            ConfirmedPaymentRecorder recorder, @Value("${payment.confirmation.secret}") String secret,
            @Value("${payment.zone}") String zone) {
        this.pending = pending;
        this.grants = grants;
        this.recorder = recorder;
        this.secret = secret;
        this.paymentZone = ZoneId.of(zone);
    }

    // PaymentService calls this before its purchase transaction commits. It sends no firm or signature.
    @PostMapping("/payment-token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void receive(@RequestBody Notice notice) {
        requireConfigured();
        String fingerprint = fingerprint(notice);
        Instant now = Instant.now();
        Instant end = notice.validTo().atZone(paymentZone).toInstant();
        if (end.isBefore(now)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        pending.discardExpired(now);
        if (pending.existsById(fingerprint)) return;
        if (pending.count() >= 4096) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        Instant deadline = now.plus(RECEIPT_WINDOW);
        pending.save(new PendingPayment(fingerprint, deadline.isBefore(end) ? deadline : end));
    }

    // Only the server-side web client can attest to an actual 2xx purchase for this firm and service.
    @PostMapping("/payment-receipt")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void confirm(@RequestHeader(name = "Authorization", defaultValue = "") String authorization,
                        @RequestBody Receipt receipt) {
        requireConfigured();
        if (!MessageDigest.isEqual(("Bearer " + secret).getBytes(StandardCharsets.UTF_8),
                                   authorization.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!"TenderService".equals(receipt.serviceName()) || receipt.firmId() == null
                || receipt.firmId().isBlank() || receipt.firmId().length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Notice notice = receipt.notice();
        String fingerprint = fingerprint(notice);
        Instant from = notice.validFrom().atZone(paymentZone).toInstant();
        Instant to = notice.validTo().atZone(paymentZone).toInstant();
        int consumed = pending.consume(fingerprint, Instant.now());
        var existing = grants.findByToken(notice.token());
        if (existing.isPresent()) {
            if (existing.get().matches(notice.methodName(), receipt.firmId(), from, to)) return;
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (consumed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        recorder.recordConfirmed(notice.token(), notice.methodName(), receipt.firmId(), from, to);
    }

    private void requireConfigured() {
        if (secret.isBlank() || secret.length() < 32) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private static String fingerprint(Notice notice) {
        if (notice == null || notice.token() == null || !TOKEN.matcher(notice.token()).matches()
                || notice.methodName() == null || !METHODS.contains(notice.methodName())
                || notice.validFrom() == null || notice.validTo() == null
                || notice.validTo().isBefore(notice.validFrom())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String fields = String.join("|", notice.token(), notice.methodName(),
                notice.validFrom().toString(), notice.validTo().toString());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(fields.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
