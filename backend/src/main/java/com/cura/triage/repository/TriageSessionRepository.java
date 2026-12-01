package com.cura.triage.repository;

import com.cura.triage.entity.TriageSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Repository for {@link TriageSession}. */
public interface TriageSessionRepository extends JpaRepository<TriageSession, Long> {

    /** A patient's sessions, newest first. */
    List<TriageSession> findByPatientIdOrderByCreatedAtDesc(Long patientId, Pageable pageable);

    /** Loads a session with a row lock so two answers to the same question cannot race. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM TriageSession s WHERE s.id = :id")
    Optional<TriageSession> findByIdWithLock(@Param("id") Long id);
}
