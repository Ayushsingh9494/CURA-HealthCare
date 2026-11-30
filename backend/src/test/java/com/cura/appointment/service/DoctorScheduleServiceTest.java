package com.cura.appointment.service;

import com.cura.appointment.dto.AppointmentResponse;
import com.cura.appointment.dto.CreateSlotsRequest;
import com.cura.appointment.dto.SlotResponse;
import com.cura.appointment.dto.UpdateAppointmentStatusRequest;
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
import com.cura.doctor.repository.DoctorRepository;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.entity.UserProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DoctorScheduleServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final Long PATIENT_ID = 10L;
    private static final Long DOCTOR_USER_ID = 20L;
    private static final Long OTHER_DOCTOR_USER_ID = 21L;

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AvailabilitySlotRepository slotRepository;
    @Mock private DoctorRepository doctorRepository;

    private DoctorScheduleService service;
    private Doctor doctor;
    private User patient;

    @BeforeEach
    void setUp() {
        service = new DoctorScheduleService(appointmentRepository, slotRepository, doctorRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
        patient = user(PATIENT_ID, Role.PATIENT, "Priya", "Sharma");
        doctor = new Doctor();
        doctor.setId(5L);
        doctor.setUser(user(DOCTOR_USER_ID, Role.DOCTOR, "Arjun", "Mehta"));
        doctor.setSpecialization("Cardiology");
        doctor.setAcceptsVideoConsultation(false);
    }

    // ── updateStatus ──────────────────────────────────────────────────────

    @Test
    void confirm_pendingFutureAppointment_setsConfirmedAndNotes() {
        Appointment a = appointment(AppointmentStatus.PENDING, NOW.plus(Duration.ofDays(1)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        AppointmentResponse r = service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, "  Bring old reports "));

        assertEquals(AppointmentStatus.CONFIRMED, r.status());
        assertEquals("Bring old reports", a.getDoctorNotes());
    }

    @Test
    void confirm_alreadyConfirmed_isRejected() {
        Appointment a = appointment(AppointmentStatus.CONFIRMED, NOW.plus(Duration.ofDays(1)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        assertThrows(CuraException.class, () -> service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null)));
    }

    @Test
    void confirm_afterSlotEnded_isRejected() {
        Appointment a = appointment(AppointmentStatus.PENDING, NOW.minus(Duration.ofHours(2)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        assertThrows(CuraException.class, () -> service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null)));
        assertEquals(AppointmentStatus.PENDING, a.getStatus());
    }

    @Test
    void complete_confirmedAppointmentThatHasStarted_setsCompleted() {
        Appointment a = appointment(AppointmentStatus.CONFIRMED, NOW.minus(Duration.ofMinutes(10)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        AppointmentResponse r = service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.COMPLETED, null));

        assertEquals(AppointmentStatus.COMPLETED, r.status());
        assertNull(a.getDoctorNotes());
    }

    @Test
    void noShow_pendingAppointmentThatHasStarted_setsNoShow() {
        Appointment a = appointment(AppointmentStatus.PENDING, NOW.minus(Duration.ofMinutes(40)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        AppointmentResponse r = service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.NO_SHOW, null));

        assertEquals(AppointmentStatus.NO_SHOW, r.status());
    }

    @Test
    void complete_beforeStart_isRejected() {
        Appointment a = appointment(AppointmentStatus.CONFIRMED, NOW.plus(Duration.ofHours(1)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        assertThrows(CuraException.class, () -> service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.COMPLETED, null)));
    }

    @Test
    void complete_cancelledAppointment_isRejected() {
        Appointment a = appointment(AppointmentStatus.CANCELLED, NOW.minus(Duration.ofMinutes(10)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        assertThrows(CuraException.class, () -> service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.COMPLETED, null)));
    }

    @Test
    void updateStatus_toCancelledOrPending_isRejected() {
        Appointment a = appointment(AppointmentStatus.PENDING, NOW.plus(Duration.ofDays(1)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        assertThrows(CuraException.class, () -> service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.CANCELLED, null)));
        assertThrows(CuraException.class, () -> service.updateStatus(500L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.PENDING, null)));
        assertEquals(AppointmentStatus.PENDING, a.getStatus());
    }

    @Test
    void updateStatus_byOtherDoctor_isDenied() {
        Appointment a = appointment(AppointmentStatus.PENDING, NOW.plus(Duration.ofDays(1)));
        when(appointmentRepository.findByIdWithLock(500L)).thenReturn(Optional.of(a));

        assertThrows(AccessDeniedException.class, () -> service.updateStatus(500L, OTHER_DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null)));
        assertThrows(AccessDeniedException.class, () -> service.updateStatus(500L, PATIENT_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null)));
    }

    @Test
    void updateStatus_missingAppointment_throwsNotFound() {
        when(appointmentRepository.findByIdWithLock(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.updateStatus(404L, DOCTOR_USER_ID,
                new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null)));
    }

    // ── slots ─────────────────────────────────────────────────────────────

    @Test
    void getMySlots_returnsDoctorsUpcomingSlots() {
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.findByDoctorIdAndStartTimeAfterOrderByStartTimeAsc(5L, NOW))
                .thenReturn(List.of(slot(1L, NOW.plus(Duration.ofHours(2)), true)));

        List<SlotResponse> slots = service.getMySlots(DOCTOR_USER_ID);

        assertEquals(1, slots.size());
        assertTrue(slots.get(0).booked());
    }

    @Test
    void getMySlots_userWithoutDoctorProfile_throwsNotFound() {
        when(doctorRepository.findByUserId(PATIENT_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.getMySlots(PATIENT_ID));
    }

    @Test
    @SuppressWarnings("unchecked")
    void createSlots_generatesConsecutiveSlots() {
        Instant start = NOW.plus(Duration.ofDays(2));
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.existsOverlapping(5L, start, start.plus(Duration.ofMinutes(90)))).thenReturn(false);
        when(slotRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<SlotResponse> created = service.createSlots(DOCTOR_USER_ID,
                new CreateSlotsRequest(start, 30, 3, SlotType.IN_PERSON));

        assertEquals(3, created.size());
        assertEquals(start, created.get(0).startTime());
        assertEquals(start.plus(Duration.ofMinutes(30)), created.get(0).endTime());
        assertEquals(start.plus(Duration.ofMinutes(60)), created.get(2).startTime());
        assertEquals(start.plus(Duration.ofMinutes(90)), created.get(2).endTime());
        assertTrue(created.stream().noneMatch(SlotResponse::booked));
    }

    @Test
    void createSlots_overlapping_returnsConflictAndSavesNothing() {
        Instant start = NOW.plus(Duration.ofDays(2));
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.existsOverlapping(eq(5L), any(), any())).thenReturn(true);

        assertThrows(ConflictException.class, () -> service.createSlots(DOCTOR_USER_ID,
                new CreateSlotsRequest(start, 30, 2, SlotType.IN_PERSON)));
        verify(slotRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void createSlots_concurrentDuplicate_mapsToConflict() {
        Instant start = NOW.plus(Duration.ofDays(2));
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.existsOverlapping(eq(5L), any(), any())).thenReturn(false);
        when(slotRepository.saveAllAndFlush(anyList())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThrows(ConflictException.class, () -> service.createSlots(DOCTOR_USER_ID,
                new CreateSlotsRequest(start, 30, 1, SlotType.IN_PERSON)));
    }

    @Test
    void createSlots_inPastOrTooFarAhead_isRejected() {
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));

        assertThrows(CuraException.class, () -> service.createSlots(DOCTOR_USER_ID,
                new CreateSlotsRequest(NOW.minus(Duration.ofMinutes(1)), 30, 1, SlotType.IN_PERSON)));
        assertThrows(CuraException.class, () -> service.createSlots(DOCTOR_USER_ID,
                new CreateSlotsRequest(NOW.plus(Duration.ofDays(91)), 30, 1, SlotType.IN_PERSON)));
        verify(slotRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void createSlots_videoWhenDoctorDoesNotOfferVideo_isRejected() {
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));

        assertThrows(CuraException.class, () -> service.createSlots(DOCTOR_USER_ID,
                new CreateSlotsRequest(NOW.plus(Duration.ofDays(1)), 30, 1, SlotType.VIDEO)));
    }

    @Test
    void deleteSlot_openSlotWithNoHistory_isDeleted() {
        AvailabilitySlot s = slot(7L, NOW.plus(Duration.ofDays(1)), false);
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.findByIdWithLock(7L)).thenReturn(Optional.of(s));
        when(appointmentRepository.existsBySlotId(7L)).thenReturn(false);

        service.deleteSlot(DOCTOR_USER_ID, 7L);

        verify(slotRepository).delete(s);
    }

    @Test
    void deleteSlot_bookedSlot_returnsConflict() {
        AvailabilitySlot s = slot(7L, NOW.plus(Duration.ofDays(1)), true);
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.findByIdWithLock(7L)).thenReturn(Optional.of(s));

        assertThrows(ConflictException.class, () -> service.deleteSlot(DOCTOR_USER_ID, 7L));
        verify(slotRepository, never()).delete(any());
    }

    @Test
    void deleteSlot_withCancelledHistory_returnsConflict() {
        AvailabilitySlot s = slot(7L, NOW.plus(Duration.ofDays(1)), false);
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.findByIdWithLock(7L)).thenReturn(Optional.of(s));
        when(appointmentRepository.existsBySlotId(7L)).thenReturn(true);

        assertThrows(ConflictException.class, () -> service.deleteSlot(DOCTOR_USER_ID, 7L));
        verify(slotRepository, never()).delete(any());
    }

    @Test
    void deleteSlot_ofAnotherDoctor_isDenied() {
        Doctor other = new Doctor();
        other.setId(6L);
        AvailabilitySlot s = new AvailabilitySlot(other, NOW.plus(Duration.ofDays(1)),
                NOW.plus(Duration.ofDays(1)).plus(Duration.ofMinutes(30)), SlotType.IN_PERSON);
        s.setId(8L);
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor));
        when(slotRepository.findByIdWithLock(8L)).thenReturn(Optional.of(s));

        assertThrows(AccessDeniedException.class, () -> service.deleteSlot(DOCTOR_USER_ID, 8L));
        verify(slotRepository, never()).delete(any());
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private static User user(Long id, Role role, String first, String last) {
        User u = new User(first.toLowerCase() + "@cura.local", "hash", role);
        u.setId(id);
        u.setProfile(new UserProfile(u, first, last, null));
        return u;
    }

    private AvailabilitySlot slot(Long id, Instant start, boolean booked) {
        AvailabilitySlot s = new AvailabilitySlot(doctor, start, start.plus(Duration.ofMinutes(30)), SlotType.IN_PERSON);
        s.setId(id);
        s.setBooked(booked);
        return s;
    }

    private Appointment appointment(AppointmentStatus status, Instant slotStart) {
        AvailabilitySlot s = slot(100L, slotStart, status != AppointmentStatus.CANCELLED);
        Appointment a = new Appointment();
        a.setId(500L);
        a.setPatient(patient);
        a.setDoctor(doctor);
        a.setSlot(s);
        a.setAppointmentType(SlotType.IN_PERSON);
        a.setStatus(status);
        return a;
    }
}
