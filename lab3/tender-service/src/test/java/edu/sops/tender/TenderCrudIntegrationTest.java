package edu.sops.tender;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import java.util.UUID;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
        "spring.datasource.url=jdbc:h2:mem:tender-test;DB_CLOSE_DELAY=-1",
        "payment.confirmation.secret=local-test-only-key-for-http-receipt"
})
class TenderCrudIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired TenderRepository tenders;
    private String confirmPurchase(String method) {
        String token = UUID.randomUUID().toString().replace("-", "");
        var notice = Map.of("token", token, "methodName", method,
                "validFrom", "2000-01-01T00:00:00", "validTo", "2099-01-01T00:00:00");
        var receipt = Map.of("firmId", "Acme", "serviceName", "TenderService", "notice", notice);
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("local-test-only-key-for-http-receipt");
        var request = new HttpEntity<>(receipt, headers);
        String path = "/internal/payment-receipt";
        assertEquals(HttpStatus.CONFLICT, http.postForEntity(path, request, Void.class).getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, http.postForEntity("/internal/payment-token", notice, Void.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, http.postForEntity(path, receipt, Void.class).getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, http.postForEntity(path, request, Void.class).getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, http.postForEntity(path, request, Void.class).getStatusCode());
        return token;
    }
    @BeforeEach void clear(){tenders.deleteAll();}
    @Test void paidCreateAndUpdatePersistAndDeleteIsAvailable(){
        String createToken = confirmPurchase("createTender");
        HttpHeaders headers=new HttpHeaders();headers.setContentType(MediaType.APPLICATION_JSON);headers.set("X-Payment-Token",createToken);
        Map<String,Object> body=Map.of("title","First","organizer","Acme","submissionDeadline","2026-12-20","status","Open");
        ResponseEntity<Tender> created=http.postForEntity("/api/tenders",new HttpEntity<>(body,headers),Tender.class);
        assertEquals(HttpStatus.CREATED,created.getStatusCode());long id=created.getBody().getId();
        assertEquals(1,http.getForObject("/api/tenders",Tender[].class).length);
        headers.set("X-Payment-Token",createToken);
        ResponseEntity<String> denied=http.exchange("/api/tenders/"+id,HttpMethod.PUT,new HttpEntity<>(Map.of("title","Changed","organizer","Acme","submissionDeadline","2026-12-20","status","Open"),headers),String.class);
        assertEquals(HttpStatus.FORBIDDEN,denied.getStatusCode());
        String updateToken = confirmPurchase("updateTender");
        headers.set("X-Payment-Token",updateToken);
        ResponseEntity<Tender> updated=http.exchange("/api/tenders/"+id,HttpMethod.PUT,new HttpEntity<>(Map.of("title","Changed","organizer","Acme","submissionDeadline","2026-12-20","status","Open"),headers),Tender.class);
        assertEquals(HttpStatus.OK,updated.getStatusCode());assertEquals("Changed",tenders.findById(id).orElseThrow().getTitle());
        http.delete("/api/tenders/"+id);assertTrue(tenders.findById(id).isEmpty());
    }
}
