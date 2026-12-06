package edu.sops.tender;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class PaymentAuthorizationTest {
    private static final Instant NOW=Instant.parse("2026-12-06T12:00:00Z");
    private PaymentAuthorization service(PaymentGrantEntity grant) {
        PaymentGrantRepository repo=mock(PaymentGrantRepository.class);
        when(repo.findByToken(anyString())).thenAnswer(i -> grant != null && grant.getToken().equals(i.getArgument(0)) ? Optional.of(grant) : Optional.empty());
        return new PaymentAuthorization(repo, Clock.fixed(NOW, ZoneOffset.UTC));
    }
    private PaymentGrantEntity grant(String token,String method,Instant from,Instant to){return new PaymentGrantEntity(token,method,"Acme",from,to);}
    @Test void refusesMissingOrUnknownToken(){assertThrows(ResponseStatusException.class,()->service(null).require(null,"createTender","Acme"));assertThrows(ResponseStatusException.class,()->service(null).require("nope","createTender","Acme"));}
    @Test void refusesTokenForDifferentMethod(){assertThrows(ResponseStatusException.class,()->service(grant("t","createTender",NOW.minusSeconds(30),NOW.plusSeconds(30))).require("t","updateTender","Acme"));}
    @Test void refusesTokenForDifferentOrganization(){assertThrows(ResponseStatusException.class,()->service(grant("t","createTender",NOW.minusSeconds(30),NOW.plusSeconds(30))).require("t","createTender","Other"));}
    @Test void allowsConfirmedTokenInsidePeriod(){assertDoesNotThrow(()->service(grant("t","createTender",NOW.minusSeconds(30),NOW.plusSeconds(30))).require("t","createTender","Acme"));}
    @Test void refusesOutsidePeriod(){assertThrows(ResponseStatusException.class,()->service(grant("t","createTender",NOW.minusSeconds(90),NOW.minusSeconds(1))).require("t","createTender","Acme"));}
}
