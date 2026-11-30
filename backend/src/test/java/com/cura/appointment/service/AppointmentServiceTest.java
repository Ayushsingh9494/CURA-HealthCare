package com.cura.appointment.service;

import com.cura.appointment.dto.AppointmentResponse;
import com.cura.appointment.dto.BookAppointmentRequest;
import com.cura.appointment.dto.SlotResponse;
import com.cura.appointment.entity.Appointment;
import com.cura.appointment.entity.AppointmentStatus;
import com.cura.appointment.entity.AvailabilitySlot;
import com.cura.appointment.entity.SlotType;
import com.cura.appointment.repository.AppointmentRepository;
import com.cura.appointment.repository.AvailabilitySlotRepository;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.doctor.entity.Doctor;
import com.cura.doctor.entity.Hospital;
import com.cura.doctor.repository.DoctorRepository;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.entity.UserProfile;
import com.cura.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final Long PATIENT_ID = 10L;
    private static final Long DOCTOR_USER_ID = 20L;
    private static final Long OTHER_USER_ID = 99L;

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AvailabilitySlotRepository slotRepository;
    @Mock private DoctorRepository doctorRepository;
    @Mock private UserRepository userRepository;

    private AppointmentService service;
    private User patient;
    private Doctor doctor;

    @BeforeEach
    void setUp() {
        service = new AppointmentService(appointmentRepository, slotRepository, doctorRepository,
                userRepository, Clock.fixed(NOW, ZoneOffset.UTC));

        patient = user(PATIENT_ID, "patient@cura.local", Role.PATIENT, "Priya", "Sharma");

        Hospital hospital = new Hospital("CURA City General Hospital", "12 Ring Road");
        hospital.setId(1L);
        doctor = new Doctor();
        doctor.setId(5L);
        doctor.setUser(user(DOCTOR_USER_ID, "dr@cura.local", Role.DOCTOR, "Arjun", "Mehta"));
        doctor.setHospital(hospital);
        doctor.setSpecialization("Cardiology");
        doctor.setAvailable(true);
    }

    // ── bookAppointment ───────────────────────────────────────────────────

    @Test
    void book_freeSlot_locksSlotMarksBookedAndCreatesPendingAppointment() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, false, NOW.plus(Duration.ofDays(1)));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));
        when(userRepository.findById(PATIENT_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> {
            Appointment a = inv.getArgument(0);
            a.setId(500L);
            return a;
        });

        AppointmentResponse response = service.bookAppointment(PATIENT_ID,
                new BookAppointmentRequest(100L, "  Chest pain follow-up ", null));

        verify(slotRepository).findByIdWithLock(100L);           // pessimistic lock path used
        verify(slotRepository, never()).findById(any());         // never the unlocked read
        assertTrue(slot.isBooked());
        assertEquals(500L, response.id());
        assertEquals(AppointmentStatus.PENDING, response.status());
        assertEquals(SlotType.IN_PERSON, response.appointmentType());
        assertEquals("Chest pain follow-up", response.reason());
        assertEquals("Dr. Arjun Mehta", response.doctorName());
        assertEquals("Priya Sharma", response.patientName());
        assertNull(response.videoRoomId());
    }

    @Test
    void book_videoSlot_assignsSimulatedVideoRoom() {
        AvailabilitySlot slot = slot(101L, SlotType.VIDEO, false, NOW.plus(Duration.ofDays(1)));
        when(slotRepository.findByIdWithLock(101L)).thenReturn(Optional.of(slot));
        when(userRepository.findById(PATIENT_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        AppointmentResponse response = service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(101L, null, null));

        assertEquals(SlotType.VIDEO, response.appointmentType());
        assertNotNull(response.videoRoomId());
        assertTrue(response.videoRoomId().startsWith("sim-room-"));
    }

    @Test
    void book_alreadyBookedSlot_throwsConflictAndCreatesNothing() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, true, NOW.plus(Duration.ofDays(1)));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));

        assertThrows(ConflictException.class,
                () -> service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(100L, null, null)));

        verify(appointmentRepository, never()).saveAndFlush(any());
        assertTrue(slot.isBooked());
    }

    @Test
    void book_sameSlotTwice_secondCallerGetsConflict() {
        // Simulates two serialised transactions sharing the same locked row:
        // the first one flips is_booked, the second one observes it after acquiring the lock.
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, false, NOW.plus(Duration.ofDays(1)));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));
        when(userRepository.findById(PATIENT_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(100L, null, null));

        assertThrows(ConflictException.class,
                () -> service.bookAppointment(OTHER_USER_ID, new BookAppointmentRequest(100L, null, null)));
        verify(appointmentRepository, times(1)).saveAndFlush(any());
    }

    @Test
    void book_whenDbUniqueIndexRejects_translatesToConflict() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, false, NOW.plus(Duration.ofDays(1)));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));
        when(userRepository.findById(PATIENT_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq"));

        assertThrows(ConflictException.class,
                () -> service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(100L, null, null)));
    }

    @Test
    void book_pastSlot_throwsDomainException() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, false, NOW.minus(Duration.ofHours(1)));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));

        CuraException ex = assertThrows(CuraException.class,
                () -> service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(100L, null, null)));
        assertFalse(ex instanceof ConflictException);
        assertFalse(slot.isBooked());
    }

    @Test
    void book_unavailableDoctor_throwsDomainException() {
        doctor.setAvailable(false);
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, false, NOW.plus(Duration.ofDays(1)));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));

        assertThrows(CuraException.class,
                () -> service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(100L, null, null)));
        assertFalse(slot.isBooked());
    }

    @Test
    void book_unknownSlot_throwsNotFound() {
        when(slotRepository.findByIdWithLock(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(404L, null, null)));
    }

    // ── cancelAppointment ─────────────────────────────────────────────────

    @Test
    void cancel_byPatient_marksCancelledAndFreesSlot() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, true, NOW.plus(Duration.ofDays(1)));
        Appointment appt = appointment(500L, slot, AppointmentStatus.PENDING);
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(appt));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));

        AppointmentResponse response = service.cancelAppointment(500L, PATIENT_ID);

        assertEquals(AppointmentStatus.CANCELLED, response.status());
        assertEquals(AppointmentStatus.CANCELLED, appt.getStatus());
        assertFalse(slot.isBooked(), "slot must be released for re-booking");
        verify(slotRepository).findByIdWithLock(100L);
    }

    @Test
    void cancel_byDoctor_isAllowed() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, true, NOW.plus(Duration.ofDays(1)));
        Appointment appt = appointment(500L, slot, AppointmentStatus.CONFIRMED);
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(appt));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));

        service.cancelAppointment(500L, DOCTOR_USER_ID);

        assertEquals(AppointmentStatus.CANCELLED, appt.getStatus());
        assertFalse(slot.isBooked());
    }

    @Test
    void cancel_thenRebook_succeeds() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, true, NOW.plus(Duration.ofDays(1)));
        Appointment appt = appointment(500L, slot, AppointmentStatus.PENDING);
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(appt));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));
        when(userRepository.findById(PATIENT_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        service.cancelAppointment(500L, PATIENT_ID);
        AppointmentResponse rebooked = service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(100L, null, null));

        assertEquals(AppointmentStatus.PENDING, rebooked.status());
        assertTrue(slot.isBooked());
    }

    @Test
    void cancel_byNonParticipant_throwsAccessDeniedAndKeepsSlotBooked() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, true, NOW.plus(Duration.ofDays(1)));
        Appointment appt = appointment(500L, slot, AppointmentStatus.PENDING);
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(appt));

        assertThrows(AccessDeniedException.class, () -> service.cancelAppointment(500L, OTHER_USER_ID));

        assertEquals(AppointmentStatus.PENDING, appt.getStatus());
        assertTrue(slot.isBooked());
        verify(slotRepository, never()).findByIdWithLock(any());
    }

    @Test
    void cancel_alreadyCancelled_throwsDomainException() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, false, NOW.plus(Duration.ofDays(1)));
        Appointment appt = appointment(500L, slot, AppointmentStatus.CANCELLED);
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(appt));

        assertThrows(CuraException.class, () -> service.cancelAppointment(500L, PATIENT_ID));
        verify(slotRepository, never()).findByIdWithLock(any());
    }

    @Test
    void cancel_unknownAppointment_throwsNotFound() {
        when(appointmentRepository.findByIdWithLock(1L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.cancelAppointment(1L, PATIENT_ID));
    }

    // ── queries ───────────────────────────────────────────────────────────

    @Test
    void getMyAppointments_forDoctor_usesDoctorProfile() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, true, NOW.plus(Duration.ofDays(1)));
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(appointmentRepository.findByDoctorIdWithDetails(5L))
                .thenReturn(List.of(appointment(500L, slot, AppointmentStatus.PENDING)));

        List<AppointmentResponse> result = service.getMyAppointments(DOCTOR_USER_ID, Role.DOCTOR);

        assertEquals(1, result.size());
        verify(appointmentRepository, never()).findByPatientIdWithDetails(any());
    }

    @Test
    void getMyAppointments_forDoctorWithoutProfile_returnsEmpty() {
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.empty());
        assertTrue(service.getMyAppointments(DOCTOR_USER_ID, Role.DOCTOR).isEmpty());
    }

    @Test
    void getMyAppointments_forAdmin_throwsAccessDenied() {
        assertThrows(AccessDeniedException.class, () -> service.getMyAppointments(1L, Role.ADMIN));
    }

    @Test
    void getAppointmentById_byNonParticipant_throwsAccessDenied() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, true, NOW.plus(Duration.ofDays(1)));
        when(appointmentRepository.findByIdWithDetails(500L))
                .thenReturn(Optional.of(appointment(500L, slot, AppointmentStatus.PENDING)));

        assertThrows(AccessDeniedException.class, () -> service.getAppointmentById(500L, OTHER_USER_ID));
    }

    @Test
    void getAvailableSlots_queriesOnlyFutureUnbookedSlots() {
        AvailabilitySlot slot = slot(100L, SlotType.VIDEO, false, NOW.plus(Duration.ofDays(1)));
        when(doctorRepository.existsById(5L)).thenReturn(true);
        when(slotRepository.findByDoctorIdAndBookedFalseAndStartTimeAfterOrderByStartTimeAsc(5L, NOW))
                .thenReturn(List.of(slot));

        List<SlotResponse> result = service.getAvailableSlots(5L);

        assertEquals(1, result.size());
        assertEquals(SlotType.VIDEO, result.get(0).slotType());
    }

    @Test
    void getAvailableSlots_unknownDoctor_throwsNotFound() {
        when(doctorRepository.existsById(404L)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> service.getAvailableSlots(404L));
    }

    @Test
    void book_capturesAppointmentLinkedToSlotDoctorAndPatient() {
        AvailabilitySlot slot = slot(100L, SlotType.IN_PERSON, false, NOW.plus(Duration.ofDays(1)));
        when(slotRepository.findByIdWithLock(100L)).thenReturn(Optional.of(slot));
        when(userRepository.findById(PATIENT_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));

        service.bookAppointment(PATIENT_ID, new BookAppointmentRequest(100L, null, "  "));

        ArgumentCaptor<Appointment> captor = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentRepository).saveAndFlush(captor.capture());
        Appointment saved = captor.getValue();
        assertSame(slot, saved.getSlot());
        assertSame(doctor, saved.getDoctor());
        assertSame(patient, saved.getPatient());
        assertNull(saved.getPatientNotes(), "blank notes are stored as null");
    }

    // ── fixtures ──────────────────────────────────────────────────────────

    private static User user(Long id, String email, Role role, String first, String last) {
        User u = new User(email, "hash", role);
        u.setId(id);
        u.setProfile(new UserProfile(u, first, last, null));
        return u;
    }

    private AvailabilitySlot slot(Long id, SlotType type, boolean booked, Instant start) {
        AvailabilitySlot s = new AvailabilitySlot(doctor, start, start.plus(Duration.ofMinutes(30)), type);
        s.setId(id);
        s.setBooked(booked);
        return s;
    }

    private Appointment appointment(Long id, AvailabilitySlot slot, AppointmentStatus status) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setPatient(patient);
        a.setDoctor(doctor);
        a.setSlot(slot);
        a.setAppointmentType(slot.getSlotType());
        a.setStatus(status);
        return a;
    }
}
