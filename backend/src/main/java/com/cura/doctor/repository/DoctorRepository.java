package com.cura.doctor.repository;

import com.cura.doctor.entity.Doctor;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

/**
 * Repository for {@link Doctor}.
 *
 * <p>Directory filtering is expressed as composable JPA {@link Specification}s
 * (see {@link Filters}) so optional filters never produce untyped {@code NULL}
 * parameters — a known PostgreSQL pitfall with {@code (:param IS NULL OR ...)} JPQL.
 */
public interface DoctorRepository extends JpaRepository<Doctor, Long>, JpaSpecificationExecutor<Doctor> {

    /** Loads doctors matching the specification with user, profile and hospital eagerly fetched. */
    @Override
    @EntityGraph(attributePaths = {"user", "user.profile", "hospital"})
    List<Doctor> findAll(Specification<Doctor> spec, Sort sort);

    /** Loads one doctor with user, profile and hospital eagerly fetched. */
    @EntityGraph(attributePaths = {"user", "user.profile", "hospital"})
    Optional<Doctor> findWithDetailsById(Long id);

    /** Finds the doctor profile linked to a user account. */
    Optional<Doctor> findByUserId(Long userId);

    /** Reusable filter specifications for the doctor directory. */
    final class Filters {

        private Filters() {
        }

        /** Case-insensitive exact match on specialization. */
        public static Specification<Doctor> specialization(String specialization) {
            return (root, query, cb) ->
                    cb.equal(cb.lower(root.get("specialization")), specialization.toLowerCase());
        }

        /** Doctors affiliated with the given hospital. */
        public static Specification<Doctor> hospital(Long hospitalId) {
            return (root, query, cb) -> cb.equal(root.get("hospital").get("id"), hospitalId);
        }

        /** Doctors that do / do not accept video consultations. */
        public static Specification<Doctor> acceptsVideo(boolean video) {
            return (root, query, cb) -> cb.equal(root.get("acceptsVideoConsultation"), video);
        }

        /** Doctors that are / are not currently accepting bookings. */
        public static Specification<Doctor> available(boolean available) {
            return (root, query, cb) -> cb.equal(root.get("available"), available);
        }

        /** Case-insensitive substring match on first name, last name, or "first last". */
        public static Specification<Doctor> nameContains(String name) {
            String pattern = "%" + name.toLowerCase().trim() + "%";
            return (root, query, cb) -> {
                Join<Object, Object> profile = root.join("user", JoinType.INNER)
                        .join("profile", JoinType.LEFT);
                var fullName = cb.lower(cb.concat(cb.concat(profile.get("firstName"), " "), profile.get("lastName")));
                return cb.like(fullName, pattern);
            };
        }
    }
}
