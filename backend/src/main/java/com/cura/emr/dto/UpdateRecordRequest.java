package com.cura.emr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Request body for {@code PUT /api/v1/records/{id}} (authoring doctor only). Replaces all editable fields. */
public record UpdateRecordRequest(
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must be at most 200 characters")
        String title,

        @Size(max = 2000, message = "diagnosis must be at most 2000 characters")
        String diagnosis,

        @Size(max = 10000, message = "clinicalNotes must be at most 10000 characters")
        String clinicalNotes,

        LocalDate followUpDate,

        boolean confidential
) {
}
