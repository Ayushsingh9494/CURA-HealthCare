package com.cura.appointment.repository;

import com.cura.appointment.entity.AvailabilitySlot;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Repository for {@link AvailabilitySlot}. */
public interface AvailabilitySlotRepository extends JpaRepository<AvailabilitySlot, Long> {

    /**
     * Loads a slot and takes a row-level write lock on it ({@code SELECT ... FOR UPDATE}).
     *
     * <p>Must be called inside a transaction. A second transaction calling this for the same id
     * blocks until the first commits or rolls back, and then sees the updated {@code is_booked}
     * value — this is what makes booking conflict-safe.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM AvailabilitySlot s WHERE s.id = :id")
    Optional<AvailabilitySlot> findByIdWithLock(@Param("id") Long id);

    /** Unbooked slots for a doctor starting after {@code from}, earliest first. */
    List<AvailabilitySlot> findByDoctorIdAndBookedFalseAndStartTimeAfterOrderByStartTimeAsc(
            Long doctorId, Instant from);

    /** All of a doctor's slots (booked or not) starting after {@code from}, earliest first. */
    List<AvailabilitySlot> findByDoctorIdAndStartTimeAfterOrderByStartTimeAsc(Long doctorId, Instant from);

    /** Whether any of the doctor's slots overlaps the half-open window {@code [start, end)}. */
    @Query("SELECT COUNT(s) > 0 FROM AvailabilitySlot s "
            + "WHERE s.doctor.id = :doctorId AND s.startTime < :end AND s.endTime > :start")
    boolean existsOverlapping(@Param("doctorId") Long doctorId,
                              @Param("start") Instant start,
                              @Param("end") Instant end);
}
