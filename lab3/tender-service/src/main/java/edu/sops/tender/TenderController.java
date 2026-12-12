package edu.sops.tender;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/tenders")
public class TenderController {
    private final TenderRepository tenders;
    private final PaymentAuthorization authorization;
    public TenderController(TenderRepository tenders, PaymentAuthorization authorization) { this.tenders=tenders; this.authorization=authorization; }
    @GetMapping public List<Tender> list(){return tenders.findAll();}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Tender create(@RequestHeader(value="X-Payment-Token", required=false) String token, @Valid @RequestBody Tender tender) {
        String organizer = tender.getOrganizer().trim();
        authorization.require(token, "createTender", organizer);
        return tenders.save(new Tender(tender.getTitle().trim(), organizer,
                tender.getSubmissionDeadline(), tender.getStatus().trim()));
    }
    @PutMapping("/{id}")
    public Tender update(@PathVariable Long id, @RequestHeader(value="X-Payment-Token", required=false) String token, @Valid @RequestBody Tender input) {
        input.setTitle(input.getTitle().trim()); input.setOrganizer(input.getOrganizer().trim()); input.setStatus(input.getStatus().trim()); authorization.require(token,"updateTender",input.getOrganizer());
        Tender t = tenders.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        t.setTitle(input.getTitle()); t.setOrganizer(input.getOrganizer()); t.setSubmissionDeadline(input.getSubmissionDeadline()); t.setStatus(input.getStatus()); return tenders.save(t);
    }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id){tenders.deleteById(id);}
}
