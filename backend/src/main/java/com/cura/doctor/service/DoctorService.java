package com.cura.doctor.service;

import com.cura.common.exception.ResourceNotFoundException;
import com.cura.doctor.dto.DoctorResponse;
import com.cura.doctor.dto.HospitalResponse;
import com.cura.doctor.entity.Doctor;
import com.cura.doctor.repository.DoctorRepository;
import com.cura.doctor.repository.DoctorRepository.Filters;
import com.cura.doctor.repository.HospitalRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * Read-side service for the doctor directory and hospital listing.
 */
@Service
public class DoctorService {

    private final DoctorRepository doctorRepository;
    private final HospitalRepository hospitalRepository;

    public DoctorService(DoctorRepository doctorRepository, HospitalRepository hospitalRepository) {
        this.doctorRepository = doctorRepository;
        this.hospitalRepository = hospitalRepository;
    }

    /**
     * Searches the doctor directory. Every filter is optional; {@code null}/blank filters are ignored.
     *
     * @param name           case-insensitive substring of the doctor's name
     * @param specialization case-insensitive exact specialization
     * @param hospitalId     hospital affiliation
     * @param acceptsVideo   whether the doctor offers video consultations
     * @param available      whether the doctor is currently accepting bookings
     * @return matching doctors ordered by specialization, then id
     */
    @Transactional(readOnly = true)
    public List<DoctorResponse> searchDoctors(String name, String specialization, Long hospitalId,
                                              Boolean acceptsVideo, Boolean available) {
        Specification<Doctor> spec = Specification.where(null);
        if (StringUtils.hasText(name)) {
            spec = spec.and(Filters.nameContains(name));
        }
        if (StringUtils.hasText(specialization)) {
            spec = spec.and(Filters.specialization(specialization.trim()));
        }
        if (hospitalId != null) {
            spec = spec.and(Filters.hospital(hospitalId));
        }
        if (acceptsVideo != null) {
            spec = spec.and(Filters.acceptsVideo(acceptsVideo));
        }
        if (available != null) {
            spec = spec.and(Filters.available(available));
        }
        return doctorRepository.findAll(spec, Sort.by("specialization", "id"))
                .stream()
                .map(DoctorResponse::from)
                .toList();
    }

    /**
     * Returns a single doctor's directory profile.
     *
     * @throws ResourceNotFoundException if no doctor has the given id
     */
    @Transactional(readOnly = true)
    public DoctorResponse getDoctor(Long id) {
        return doctorRepository.findWithDetailsById(id)
                .map(DoctorResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor", id));
    }

    /**
     * Lists all hospitals alphabetically.
     */
    @Transactional(readOnly = true)
    public List<HospitalResponse> listHospitals() {
        return hospitalRepository.findAllByOrderByNameAsc()
                .stream()
                .map(HospitalResponse::from)
                .toList();
    }
}
