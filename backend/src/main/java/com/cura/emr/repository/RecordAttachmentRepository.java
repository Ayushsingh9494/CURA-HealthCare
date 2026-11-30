package com.cura.emr.repository;

import com.cura.emr.entity.RecordAttachment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Repository for {@link RecordAttachment}. */
public interface RecordAttachmentRepository extends JpaRepository<RecordAttachment, Long> {

    /** Attachments of a record, oldest first. */
    @EntityGraph(attributePaths = {"uploadedBy", "uploadedBy.profile"})
    @Query("SELECT a FROM RecordAttachment a WHERE a.record.id = :recordId ORDER BY a.uploadedAt ASC")
    List<RecordAttachment> findByRecordIdWithUploader(@Param("recordId") Long recordId);

    /** One attachment with its record (for the access check). */
    @EntityGraph(attributePaths = {"record", "record.patient", "record.doctor", "record.doctor.user", "uploadedBy"})
    @Query("SELECT a FROM RecordAttachment a WHERE a.id = :id")
    Optional<RecordAttachment> findByIdWithRecord(@Param("id") Long id);

    /** Number of attachments per record, for list views. */
    long countByRecordId(Long recordId);
}
