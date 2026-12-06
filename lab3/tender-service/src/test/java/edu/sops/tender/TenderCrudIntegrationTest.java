package edu.sops.tender;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import java.time.Instant;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties="spring.datasource.url=jdbc:h2:mem:tender-test;DB_CLOSE_DELAY=-1")
class TenderCrudIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired TenderRepository tenders;
    @Autowired ConfirmedPaymentRecorder recorder;
    @BeforeEach void clear(){tenders.deleteAll();}
    @Test void paidCreateAndUpdatePersistAndDeleteIsAvailable(){
        recorder.recordConfirmed("create-test","createTender","Acme",Instant.parse("2000-01-01T00:00:00Z"),Instant.parse("2099-01-01T00:00:00Z"));
        HttpHeaders headers=new HttpHeaders();headers.setContentType(MediaType.APPLICATION_JSON);headers.set("X-Payment-Token","create-test");
        Map<String,Object> body=Map.of("title","First","organizer","Acme","submissionDeadline","2026-12-20","status","Open");
        ResponseEntity<Tender> created=http.postForEntity("/api/tenders",new HttpEntity<>(body,headers),Tender.class);
        assertEquals(HttpStatus.CREATED,created.getStatusCode());long id=created.getBody().getId();
        assertEquals(1,http.getForObject("/api/tenders",Tender[].class).length);
        headers.set("X-Payment-Token","create-test");
        ResponseEntity<String> denied=http.exchange("/api/tenders/"+id,HttpMethod.PUT,new HttpEntity<>(Map.of("title","Changed","organizer","Acme","submissionDeadline","2026-12-20","status","Open"),headers),String.class);
        assertEquals(HttpStatus.FORBIDDEN,denied.getStatusCode());
        recorder.recordConfirmed("update-test","updateTender","Acme",Instant.parse("2000-01-01T00:00:00Z"),Instant.parse("2099-01-01T00:00:00Z"));
        headers.set("X-Payment-Token","update-test");
        ResponseEntity<Tender> updated=http.exchange("/api/tenders/"+id,HttpMethod.PUT,new HttpEntity<>(Map.of("title","Changed","organizer","Acme","submissionDeadline","2026-12-20","status","Open"),headers),Tender.class);
        assertEquals(HttpStatus.OK,updated.getStatusCode());assertEquals("Changed",tenders.findById(id).orElseThrow().getTitle());
        http.delete("/api/tenders/"+id);assertTrue(tenders.findById(id).isEmpty());
    }
}
