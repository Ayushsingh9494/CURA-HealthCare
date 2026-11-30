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
import com.cura.doctor.repository.DoctorRepository;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Appointment booking, cancellation and lookup.
 *
 * <p><strong>Concurrency</strong>: booking and cancellation take a row-level lock on the
 * availability slot ({@code SELECT ... FOR UPDATE}) before reading or changing
 * {@code is_booked}, so two patients racing for the same slot are serialised: the second
 * one waits, then sees {@code is_booked = true} and receives a 409 Conflict.
 * The partial unique index {@code uq_appointments_active_slot} is a second, database-level guard.
 */
@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);

    private final AppointmentRepository appointmentRepository;
    private final AvailabilitySlotRepository slotRepository;
    private final DoctorRepository doctorRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public AppointmentService(AppointmentRepository appointmentRepository,
                              AvailabilitySlotRepository slotRepository,
                              DoctorRepository doctorRepository,
                              UserRepository userRepository,
                              Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.slotRepository = slotRepository;
        this.doctorRepository = doctorRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /**
     * Books a slot for a patient in a single transaction.
     *
     * <ol>
     *   <li>Locks the slot row ({@code SELECT ... FOR UPDATE}).</li>
     *   <li>Rejects with 409 if it is already booked.</li>
     *   <li>Rejects with 422 if the slot has started or the doctor is not accepting bookings.</li>
     *   <li>Marks the slot booked and creates a {@code PENDING} appointment.</li>
     * </ol>
     *
     * @param patientId authenticated patient's user id
     * @param request   slot to book plus optional reason/notes
     * @return the created appointment
     * @throws ResourceNotFoundException if the slot or patient does not exist
     * @throws ConflictException         if the slot is already booked
     * @throws CuraException             if the slot is in the past or the doctor is unavailable
     */
    @Transactional
    public AppointmentResponse bookAppointment(Long patientId, BookAppointmentRequest request) {
        AvailabilitySlot slot = slotRepository.findByIdWithLock(request.slotId())
                .orElseThrow(() -> new ResourceNotFoundException("Slot", request.slotId()));

        if (slot.isBooked()) {
            throw new ConflictException("This slot has already been booked. Please choose another slot.");
        }
        if (!slot.getStartTime().isAfter(Instant.now(clock))) {
            throw new CuraException("Cannot book a slot that has already started");
        }

        Doctor doctor = slot.getDoctor();
        if (!doctor.isAvailable()) {
            throw new CuraException("This doctor is not currently accepting bookings");
        }

        User patient = userRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException("User", patientId));

        slot.setBooked(true);

        Appointment appointment = new Appointment();
        appointment.setPatient(patient);
        appointment.setDoctor(doctor);
        appointment.setSlot(slot);
        appointment.setAppointmentType(slot.getSlotType());
        appointment.setStatus(AppointmentStatus.PENDING);
        appointment.setReason(trimToNull(request.reason()));
        appointment.setPatientNotes(trimToNull(request.patientNotes()));
        if (slot.getSlotType() == SlotType.VIDEO) {
            // Simulated room identifier — real video integration is planned for M9.
            appointment.setVideoRoomId("sim-room-" + UUID.randomUUID());
        }

        Appointment saved;
        try {
            saved = appointmentRepository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException e) {
            // Defence in depth: the partial unique index rejected a second active booking.
            throw new ConflictException("This slot has already been booked. Please choose another slot.");
        }

        log.info("Appointment {} booked on slot {}", saved.getId(), slot.getId());
        return AppointmentResponse.from(saved);
    }

    /**
     * Cancels an appointment and frees its slot so it can be booked again.
     *
     * <p>Only the patient who booked it or the doctor it is with may cancel.
     * Both the appointment and the slot rows are locked for the duration of the transaction.
     *
     * @param appointmentId appointment to cancel
     * @param userId        authenticated user's id
     * @return the cancelled appointment
     * @throws ResourceNotFoundException if the appointment does not exist
     * @throws AccessDeniedException     if the caller is not a participant
     * @throws CuraException             if the appointment is already cancelled, completed or no-show
     */
    @Transactional
    public AppointmentResponse cancelAppointment(Long appointmentId, Long userId) {
        Appointment appointment = appointmentRepository.findByIdWithLock(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));

        assertParticipant(appointment, userId);

        if (!appointment.getStatus().isCancellable()) {
            throw new CuraException("Appointment cannot be cancelled in status " + appointment.getStatus());
        }

        AvailabilitySlot slot = slotRepository.findByIdWithLock(appointment.getSlot().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Slot", appointment.getSlot().getId()));

        appointment.setStatus(AppointmentStatus.CANCELLED);
        slot.setBooked(false);

        log.info("Appointment {} cancelled; slot {} released", appointment.getId(), slot.getId());
        return AppointmentResponse.from(appointment);
    }

    /**
     * Lists the appointments visible to the caller: a patient's own bookings,
     * or a doctor's schedule.
     *
     * @throws AccessDeniedException for roles other than PATIENT and DOCTOR
     */
    @Transactional(readOnly = true)
    public List<AppointmentResponse> getMyAppointments(Long userId, Role role) {
        return switch (role) {
            case PATIENT -> getPatientAppointments(userId);
            case DOCTOR -> getDoctorAppointments(userId);
            default -> throw new AccessDeniedException("Only patients and doctors have appointments");
        };
    }

    /**
     * Lists all appointments booked by a patient, soonest first.
     */
    @Transactional(readOnly = true)
    public List<AppointmentResponse> getPatientAppointments(Long patientId) {
        return appointmentRepository.findByPatientIdWithDetails(patientId)
                .stream().map(AppointmentResponse::from).toList();
    }

    /**
     * Lists all appointments for the doctor profile linked to a user account, soonest first.
     * Returns an empty list if the user has no doctor profile yet.
     */
    @Transactional(readOnly = true)
    public List<AppointmentResponse> getDoctorAppointments(Long doctorUserId) {
        return doctorRepository.findByUserId(doctorUserId)
                .map(d -> appointmentRepository.findByDoctorIdWithDetails(d.getId())
                        .stream().map(AppointmentResponse::from).toList())
                .orElse(List.of());
    }

    /**
     * Returns one appointment if the caller is its patient or doctor.
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if the caller is not a participant
     */
    @Transactional(readOnly = true)
    public AppointmentResponse getAppointmentById(Long appointmentId, Long userId) {
        Appointment appointment = appointmentRepository.findByIdWithDetails(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
        assertParticipant(appointment, userId);
        return AppointmentResponse.from(appointment);
    }

    /**
     * Lists a doctor's unbooked slots that have not started yet, earliest first.
     *
     * @throws ResourceNotFoundException if the doctor does not exist
     */
    @Transactional(readOnly = true)
    public List<SlotResponse> getAvailableSlots(Long doctorId) {
        if (!doctorRepository.existsById(doctorId)) {
            throw new ResourceNotFoundException("Doctor", doctorId);
        }
        return slotRepository
                .findByDoctorIdAndBookedFalseAndStartTimeAfterOrderByStartTimeAsc(doctorId, Instant.now(clock))
                .stream().map(SlotResponse::from).toList();
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private void assertParticipant(Appointment appointment, Long userId) {
        boolean isPatient = Objects.equals(appointment.getPatient().getId(), userId);
        boolean isDoctor = Objects.equals(appointment.getDoctor().getUser().getId(), userId);
        if (!isPatient && !isDoctor) {
            throw new AccessDeniedException("You are not a participant in this appointment");
        }
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
