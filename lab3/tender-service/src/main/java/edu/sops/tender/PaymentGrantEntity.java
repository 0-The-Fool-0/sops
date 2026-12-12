package edu.sops.tender;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity
public class PaymentGrantEntity {
    @Id private String token;
    private String methodName;
    private String organization;
    private Instant validFrom;
    private Instant validTo;
    protected PaymentGrantEntity() {}
    public PaymentGrantEntity(String token, String methodName, String organization, Instant validFrom, Instant validTo) {
        this.token=token; this.methodName=methodName; this.organization=organization; this.validFrom=validFrom; this.validTo=validTo;
    }
    public boolean permits(String method, String requestedOrganization, Instant now) { return methodName.equals(method) && organization.equals(requestedOrganization) && !now.isBefore(validFrom) && !now.isAfter(validTo); }
    boolean matches(String method, String firm, Instant from, Instant to) {
        return methodName.equals(method) && organization.equals(firm)
                && validFrom.equals(from) && validTo.equals(to);
    }
    public String getToken(){return token;}
}
