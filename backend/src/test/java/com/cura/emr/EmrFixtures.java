package com.cura.emr;

import com.cura.appointment.entity.Appointment;
import com.cura.appointment.entity.AppointmentStatus;
import com.cura.appointment.entity.AvailabilitySlot;
import com.cura.appointment.entity.SlotType;
import com.cura.doctor.entity.Doctor;
import com.cura.emr.entity.MedicalRecord;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.entity.UserProfile;

import java.time.Instant;

/** Synthetic entities shared by the EMR unit tests. */
public final class EmrFixtures {

    public static final Long PATIENT_A = 10L;
    public static final Long PATIENT_B = 11L;
    public static final Long DOCTOR_USER = 20L;
    public static final Long OTHER_DOCTOR_USER = 21L;
    public static final Long ADMIN_USER = 1L;

    private EmrFixtures() {
    }

    public static User user(Long id, Role role, String first) {
        User u = new User(first.toLowerCase() + "@cura.local", "hash", role);
        u.setId(id);
        u.setProfile(new UserProfile(u, first, "Test", null));
        return u;
    }

    public static Doctor doctor(Long doctorId, Long userId) {
        Doctor d = new Doctor();
        d.setId(doctorId);
        d.setUser(user(userId, Role.DOCTOR, "Doc" + doctorId));
        d.setSpecialization("Cardiology");
        return d;
    }

    public static Appointment appointment(Long id, User patient, Doctor doctor, AppointmentStatus status) {
        Instant start = Instant.parse("2026-12-02T04:30:00Z");
        AvailabilitySlot slot = new AvailabilitySlot(doctor, start, start.plusSeconds(1800), SlotType.IN_PERSON);
        slot.setId(id + 1000);
        Appointment a = new Appointment();
        a.setId(id);
        a.setPatient(patient);
        a.setDoctor(doctor);
        a.setSlot(slot);
        a.setAppointmentType(SlotType.IN_PERSON);
        a.setStatus(status);
        return a;
    }

    public static MedicalRecord record(Long id, User patient, Doctor author, boolean confidential) {
        MedicalRecord r = new MedicalRecord();
        r.setId(id);
        r.setPatient(patient);
        r.setDoctor(author);
        r.setTitle("Synthetic consultation");
        r.setConfidential(confidential);
        return r;
    }
}
