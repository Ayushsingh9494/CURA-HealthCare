package com.cura.triage.entity;

import com.cura.user.entity.User;
import jakarta.persistence.*;

import java.time.Instant;

/** One triage interview. Answers are stored as a JSON object (question code -> true/false) in the order asked. */
@Entity
@Table(name = "triage_sessions")
public class TriageSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private User patient;

    @Column(name = "age", nullable = false, updatable = false)
    private int age;

    @Column(name = "sex", nullable = false, length = 1, updatable = false)
    private String sex;

    @Column(name = "complaint_code", nullable = false, length = 20, updatable = false)
    private String complaintCode;

    @Column(name = "answers", nullable = false, columnDefinition = "TEXT")
    private String answers = "{}";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TriageStatus status = TriageStatus.IN_PROGRESS;

    @Column(name = "urgency", length = 20)
    private String urgency;

    @Column(name = "specialty", length = 100)
    private String specialty;

    @Column(name = "red_flag_rule", length = 10)
    private String redFlagRule;

    @Column(name = "model_version", nullable = false, length = 40, updatable = false)
    private String modelVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    public TriageSession() {
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public User getPatient() { return patient; }
    public void setPatient(User patient) { this.patient = patient; }
    public int getAge() { return age; }
    public void setAge(int age) { this.age = age; }
    public String getSex() { return sex; }
    public void setSex(String sex) { this.sex = sex; }
    public String getComplaintCode() { return complaintCode; }
    public void setComplaintCode(String complaintCode) { this.complaintCode = complaintCode; }
    public String getAnswers() { return answers; }
    public void setAnswers(String answers) { this.answers = answers; }
    public TriageStatus getStatus() { return status; }
    public void setStatus(TriageStatus status) { this.status = status; }
    public String getUrgency() { return urgency; }
    public void setUrgency(String urgency) { this.urgency = urgency; }
    public String getSpecialty() { return specialty; }
    public void setSpecialty(String specialty) { this.specialty = specialty; }
    public String getRedFlagRule() { return redFlagRule; }
    public void setRedFlagRule(String redFlagRule) { this.redFlagRule = redFlagRule; }
    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
