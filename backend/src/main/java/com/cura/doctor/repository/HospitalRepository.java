package com.cura.doctor.repository;

import com.cura.doctor.entity.Hospital;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Repository for {@link Hospital}. */
public interface HospitalRepository extends JpaRepository<Hospital, Long> {

    /** All hospitals ordered alphabetically. */
    List<Hospital> findAllByOrderByNameAsc();
}
