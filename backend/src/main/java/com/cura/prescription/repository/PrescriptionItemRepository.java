package com.cura.prescription.repository;

import com.cura.prescription.entity.PrescriptionItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** Repository for {@link PrescriptionItem}. */
public interface PrescriptionItemRepository extends JpaRepository<PrescriptionItem, Long> {

    /** Items of a prescription in creation order, with the reviewing doctor loaded. */
    @EntityGraph(attributePaths = {"reviewedBy", "reviewedBy.profile"})
    @Query("SELECT i FROM PrescriptionItem i WHERE i.prescription.id = :prescriptionId ORDER BY i.id ASC")
    List<PrescriptionItem> findByPrescriptionId(@Param("prescriptionId") Long prescriptionId);
}
