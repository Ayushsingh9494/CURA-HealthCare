package com.cura.doctor.service;

import com.cura.common.exception.ResourceNotFoundException;
import com.cura.doctor.dto.DoctorResponse;
import com.cura.doctor.dto.HospitalResponse;
import com.cura.doctor.entity.Doctor;
import com.cura.doctor.entity.Hospital;
import com.cura.doctor.repository.DoctorRepository;
import com.cura.doctor.repository.HospitalRepository;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.entity.UserProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DoctorServiceTest {

    @Mock private DoctorRepository doctorRepository;
    @Mock private HospitalRepository hospitalRepository;

    private DoctorService service;
    private Doctor doctor;
    private Hospital hospital;

    @BeforeEach
    void setUp() {
        service = new DoctorService(doctorRepository, hospitalRepository);

        hospital = new Hospital("CURA City General Hospital", "12 Ring Road");
        hospital.setId(1L);
        hospital.setEmergencyCapable(true);

        User user = new User("dr@cura.local", "hash", Role.DOCTOR);
        user.setId(20L);
        user.setProfile(new UserProfile(user, "Arjun", "Mehta", null));

        doctor = new Doctor();
        doctor.setId(5L);
        doctor.setUser(user);
        doctor.setHospital(hospital);
        doctor.setSpecialization("Cardiology");
        doctor.setConsultationFee(new BigDecimal("1200.00"));
        doctor.setMedicalLicenseNo("SYN-CARD-0001");
        doctor.setAcceptsVideoConsultation(true);
    }

    @SuppressWarnings("unchecked")
    @Test
    void searchDoctors_mapsEntitiesToDtos() {
        when(doctorRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(doctor));

        List<DoctorResponse> result = service.searchDoctors("mehta", "Cardiology", 1L, true, true);

        assertEquals(1, result.size());
        DoctorResponse r = result.get(0);
        assertEquals("Dr. Arjun Mehta", r.fullName());
        assertEquals(20L, r.userId());
        assertEquals("CURA City General Hospital", r.hospital().name());
        assertTrue(r.acceptsVideoConsultation());
    }

    @SuppressWarnings("unchecked")
    @Test
    void searchDoctors_withNoFilters_stillQueries() {
        when(doctorRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertTrue(service.searchDoctors(null, "  ", null, null, null).isEmpty());
        verify(doctorRepository).findAll(any(Specification.class), any(Sort.class));
    }

    @Test
    void getDoctor_existing_returnsDto() {
        when(doctorRepository.findWithDetailsById(5L)).thenReturn(Optional.of(doctor));

        DoctorResponse r = service.getDoctor(5L);

        assertEquals(5L, r.id());
        assertEquals("Cardiology", r.specialization());
    }

    @Test
    void getDoctor_missing_throwsNotFound() {
        when(doctorRepository.findWithDetailsById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.getDoctor(404L));
    }

    @Test
    void getDoctor_withoutProfile_fallsBackToId() {
        doctor.getUser().setProfile(null);
        when(doctorRepository.findWithDetailsById(5L)).thenReturn(Optional.of(doctor));

        assertEquals("Dr. #5", service.getDoctor(5L).fullName());
    }

    @Test
    void listHospitals_mapsEntities() {
        when(hospitalRepository.findAllByOrderByNameAsc()).thenReturn(List.of(hospital));

        List<HospitalResponse> result = service.listHospitals();

        assertEquals(1, result.size());
        assertTrue(result.get(0).emergencyCapable());
    }
}
