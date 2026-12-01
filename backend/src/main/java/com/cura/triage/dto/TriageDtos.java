package com.cura.triage.dto;

import com.cura.audit.AuditableResource;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;

/** Request and response bodies for the triage API. */
public final class TriageDtos {

    /** Fixed text required on every AI triage output (AGENTS.md). */
    public static final String DISCLAIMER = "This is AI-assisted guidance and NOT a validated medical diagnosis.";

    private TriageDtos() {
    }

    /** Starts an interview. Sex is F or M because the training data (DDXPlus) only has those two values. */
    public record StartRequest(
            @NotNull(message = "age is required")
            @Min(value = 0, message = "age must be at least 0")
            @Max(value = 120, message = "age must be at most 120")
            Integer age,

            @NotBlank(message = "sex is required")
            @Pattern(regexp = "[FM]", message = "sex must be F or M")
            String sex,

            @NotBlank(message = "complaintCode is required")
            String complaintCode
    ) {
    }

    /** Answers the question the server asked last; {@code questionCode} must match it. */
    public record AnswerRequest(
            @NotBlank(message = "questionCode is required")
            String questionCode,

            @NotNull(message = "answer is required")
            Boolean answer
    ) {
    }

    /** A main complaint the patient can choose. */
    public record ComplaintResponse(String code, String text) {
    }

    /** The next question, when the interview is still running. */
    public record QuestionView(String code, String text, int number, boolean screening) {
    }

    /** The outcome. The predicted condition is never included. */
    public record ResultView(
            String urgency,
            String headline,
            String advice,
            String specialty,
            String redFlag,
            String disclaimer,
            String modelVersion
    ) {
    }

    /** A triage session: exactly one of {@code question} (in progress) or {@code result} (completed) is set. */
    public record SessionResponse(
            Long id,
            String status,
            String complaintCode,
            String complaintText,
            int answered,
            QuestionView question,
            ResultView result,
            Instant createdAt,
            Instant completedAt
    ) implements AuditableResource {
        @Override
        public Long auditResourceId() {
            return id;
        }
    }
}
