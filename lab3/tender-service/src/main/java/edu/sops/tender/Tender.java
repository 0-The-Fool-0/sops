package edu.sops.tender;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;

@Entity
public class Tender {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @NotBlank private String title;
    @NotBlank private String organizer;
    private LocalDate submissionDeadline;
    @NotBlank private String status;

    protected Tender() {}
    public Tender(String title, String organizer, LocalDate submissionDeadline, String status) {
        this.title=title; this.organizer=organizer; this.submissionDeadline=submissionDeadline; this.status=status;
    }
    public Long getId(){return id;} public String getTitle(){return title;} public void setTitle(String v){title=v;}
    public String getOrganizer(){return organizer;} public void setOrganizer(String v){organizer=v;}
    public LocalDate getSubmissionDeadline(){return submissionDeadline;} public void setSubmissionDeadline(LocalDate v){submissionDeadline=v;}
    public String getStatus(){return status;} public void setStatus(String v){status=v;}
}
