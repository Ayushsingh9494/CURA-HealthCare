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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Doctor-side schedule management: moving appointments through their lifecycle
 * and publishing / withdrawing availability slots.
 *
 * <p>Status transitions (cancellation is handled by {@link AppointmentService} because it frees the slot):
 * <pre>
 *   PENDING   -&gt; CONFIRMED            (before the slot ends)
 *   PENDING   -&gt; COMPLETED | NO_SHOW  (once the slot has started)
 *   CONFIRMED -&gt; COMPLETED | NO_SHOW  (once the slot has started)
 * </pre>
 */
@Service
public class DoctorScheduleService {

    private static final Logger log = LoggerFactory.getLogger(DoctorScheduleService.class);

    /** How far ahead a doctor may publish slots. */
    static final Duration MAX_ADVANCE = Duration.ofDays(90);

    private final AppointmentRepository appointmentRepository;
    private final AvailabilitySlotRepository slotRepository;
    private final DoctorRepository doctorRepository;
    private final Clock clock;

    public DoctorScheduleService(AppointmentRepository appointmentRepository,
                                 AvailabilitySlotRepository slotRepository,
                                 DoctorRepository doctorRepository,
                                 Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.slotRepository = slotRepository;
        this.doctorRepository = doctorRepository;
        this.clock = clock;
    }

    /**
     * Moves one of the doctor's appointments to {@code CONFIRMED}, {@code COMPLETED} or {@code NO_SHOW},
     * optionally recording doctor notes. The appointment row is locked for the transaction.
     *
     * @param appointmentId appointment to update
     * @param doctorUserId  authenticated doctor's user id
     * @param request       target status and optional notes
     * @return the updated appointment
     * @throws ResourceNotFoundException if the appointment does not exist
     * @throws AccessDeniedException     if the caller is not the appointment's doctor
     * @throws CuraException             if the transition is not allowed (422)
     */
    @Transactional
    public AppointmentResponse updateStatus(Long appointmentId, Long doctorUserId,
                                            UpdateAppointmentStatusRequest request) {
        Appointment appointment = appointmentRepository.findByIdWithLock(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));

        if (!Objects.equals(appointment.getDoctor().getUser().getId(), doctorUserId)) {
            throw new AccessDeniedException("Only the appointment's doctor can change its status");
        }

        AppointmentStatus current = appointment.getStatus();
        AppointmentStatus target = request.status();
        Instant now = Instant.now(clock);
        AvailabilitySlot slot = appointment.getSlot();

        switch (target) {
            case CONFIRMED -> {
                if (current != AppointmentStatus.PENDING) {
                    throw new CuraException("Only PENDING appointments can be confirmed (current: " + current + ")");
                }
                if (!slot.getEndTime().isAfter(now)) {
                    throw new CuraException("Cannot confirm an appointment whose time has already passed");
                }
            }
            case COMPLETED, NO_SHOW -> {
                if (!current.isCancellable()) {
                    throw new CuraException("Appointment is already " + current);
                }
                if (slot.getStartTime().isAfter(now)) {
                    throw new CuraException("Cannot mark an appointment " + target + " before it has started");
                }
            }
            default -> throw new CuraException(
                    "Status can only be set to CONFIRMED, COMPLETED or NO_SHOW; use the cancel endpoint to cancel");
        }

        appointment.setStatus(target);
        String notes = trimToNull(request.doctorNotes());
        if (notes != null) {
            appointment.setDoctorNotes(notes);
        }

        log.info("Appointment {} moved {} -> {}", appointment.getId(), current, target);
        return AppointmentResponse.from(appointment);
    }

    /**
     * Lists the doctor's own slots that have not started yet, booked or not, earliest first.
     *
     * @throws ResourceNotFoundException if the user has no doctor profile
     */
    @Transactional(readOnly = true)
    public List<SlotResponse> getMySlots(Long doctorUserId) {
        Doctor doctor = requireDoctor(doctorUserId);
        return slotRepository.findByDoctorIdAndStartTimeAfterOrderByStartTimeAsc(doctor.getId(), Instant.now(clock))
                .stream().map(SlotResponse::from).toList();
    }

    /**
     * Publishes {@code count} consecutive slots of {@code durationMinutes} each.
     * All-or-nothing: if any generated slot would overlap an existing one, nothing is created.
     *
     * @return the created slots, earliest first
     * @throws ResourceNotFoundException if the user has no doctor profile
     * @throws CuraException             if the start is in the past / too far ahead, or VIDEO is not offered (422)
     * @throws ConflictException         if the window overlaps an existing slot (409)
     */
    @Transactional
    public List<SlotResponse> createSlots(Long doctorUserId, CreateSlotsRequest request) {
        Doctor doctor = requireDoctor(doctorUserId);
        Instant now = Instant.now(clock);
        Instant start = request.startTime();

        if (!start.isAfter(now)) {
            throw new CuraException("Slots must start in the future");
        }
        if (start.isAfter(now.plus(MAX_ADVANCE))) {
            throw new CuraException("Slots can be published at most " + MAX_ADVANCE.toDays() + " days ahead");
        }
        if (request.slotType() == SlotType.VIDEO && !doctor.isAcceptsVideoConsultation()) {
            throw new CuraException("Your profile does not accept video consultations");
        }

        Duration length = Duration.ofMinutes(request.durationMinutes());
        Instant windowEnd = start.plus(length.multipliedBy(request.count()));
        if (slotRepository.existsOverlapping(doctor.getId(), start, windowEnd)) {
            throw new ConflictException("These times overlap one of your existing slots");
        }

        List<AvailabilitySlot> slots = new ArrayList<>(request.count());
        for (int i = 0; i < request.count(); i++) {
            Instant s = start.plus(length.multipliedBy(i));
            slots.add(new AvailabilitySlot(doctor, s, s.plus(length), request.slotType()));
        }

        List<AvailabilitySlot> saved;
        try {
            saved = slotRepository.saveAllAndFlush(slots);
        } catch (DataIntegrityViolationException e) {
            // uq_slot_doctor_start caught a concurrent insert for the same start time.
            throw new ConflictException("These times overlap one of your existing slots");
        }

        log.info("Doctor {} published {} slot(s)", doctor.getId(), saved.size());
        return saved.stream().map(SlotResponse::from).toList();
    }

    /**
     * Withdraws one of the doctor's unbooked slots.
     *
     * <p>Slots that are booked, or that have any appointment history (even cancelled),
     * are kept so that appointment records stay intact.
     *
     * @throws ResourceNotFoundException if the slot or doctor profile does not exist
     * @throws AccessDeniedException     if the slot belongs to another doctor
     * @throws ConflictException         if the slot is booked or has appointment history (409)
     */
    @Transactional
    public void deleteSlot(Long doctorUserId, Long slotId) {
        Doctor doctor = requireDoctor(doctorUserId);
        AvailabilitySlot slot = slotRepository.findByIdWithLock(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Slot", slotId));

        if (!Objects.equals(slot.getDoctor().getId(), doctor.getId())) {
            throw new AccessDeniedException("You can only remove your own slots");
        }
        if (slot.isBooked()) {
            throw new ConflictException("This slot is booked. Cancel the appointment first.");
        }
        if (appointmentRepository.existsBySlotId(slotId)) {
            throw new ConflictException("This slot has appointment history and cannot be removed");
        }

        slotRepository.delete(slot);
        log.info("Doctor {} removed slot {}", doctor.getId(), slotId);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private Doctor requireDoctor(Long doctorUserId) {
        return doctorRepository.findByUserId(doctorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("No doctor profile is linked to this account"));
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
