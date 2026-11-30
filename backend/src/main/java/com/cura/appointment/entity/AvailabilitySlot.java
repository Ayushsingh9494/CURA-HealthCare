package com.cura.appointment.entity;

import com.cura.doctor.entity.Doctor;
import jakarta.persistence.*;
import java.time.Instant;

/**
 * A bookable time window published by a doctor.
 *
 * <p>{@code booked} is only ever flipped while the row is held under a
 * {@code SELECT ... FOR UPDATE} lock (see {@code AvailabilitySlotRepository#findByIdWithLock}).
 */
@Entity
@Table(name = "availability_slots")
public class AvailabilitySlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time", nullable = false)
    private Instant endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "slot_type", nullable = false, length = 20)
    private SlotType slotType = SlotType.IN_PERSON;

    @Column(name = "is_booked", nullable = false)
    private boolean booked;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public AvailabilitySlot() {
    }

    public AvailabilitySlot(Doctor doctor, Instant startTime, Instant endTime, SlotType slotType) {
        this.doctor = doctor;
        this.startTime = startTime;
        this.endTime = endTime;
        this.slotType = slotType;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Doctor getDoctor() { return doctor; }
    public void setDoctor(Doctor doctor) { this.doctor = doctor; }

    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }

    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }

    public SlotType getSlotType() { return slotType; }
    public void setSlotType(SlotType slotType) { this.slotType = slotType; }

    public boolean isBooked() { return booked; }
    public void setBooked(boolean booked) { this.booked = booked; }

    public Instant getCreatedAt() { return createdAt; }
}
