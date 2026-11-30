package com.cura.doctor.dto;

import com.cura.doctor.entity.Doctor;
import com.cura.user.entity.UserProfile;

import java.math.BigDecimal;

/** Public directory view of a doctor. Contains no patient data. */
public record DoctorResponse(
        Long id,
        Long userId,
        String firstName,
        String lastName,
        String fullName,
        String specialization,
        Integer yearsOfExperience,
        BigDecimal consultationFee,
        String bio,
        String medicalLicenseNo,
        boolean acceptsVideoConsultation,
        boolean available,
        HospitalResponse hospital
) {
    /** Maps an entity (with user, profile and hospital initialised) to its response DTO. */
    public static DoctorResponse from(Doctor d) {
        UserProfile p = d.getUser() != null ? d.getUser().getProfile() : null;
        String first = p != null ? p.getFirstName() : null;
        String last = p != null ? p.getLastName() : null;
        return new DoctorResponse(
                d.getId(),
                d.getUser() != null ? d.getUser().getId() : null,
                first,
                last,
                displayName(d),
                d.getSpecialization(),
                d.getYearsOfExperience(),
                d.getConsultationFee(),
                d.getBio(),
                d.getMedicalLicenseNo(),
                d.isAcceptsVideoConsultation(),
                d.isAvailable(),
                HospitalResponse.from(d.getHospital()));
    }

    /** "Dr. First Last", falling back to "Dr. #id" if the profile is missing. */
    public static String displayName(Doctor d) {
        UserProfile p = d.getUser() != null ? d.getUser().getProfile() : null;
        if (p == null) {
            return "Dr. #" + d.getId();
        }
        return ("Dr. " + p.getFirstName() + " " + p.getLastName()).trim();
    }
}
