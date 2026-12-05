package com.gymmanagement.repository;

import com.gymmanagement.entity.Trainer;
import com.gymmanagement.enums.TrainerStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TrainerRepository extends JpaRepository<Trainer, Long> {

    Optional<Trainer> findByIdAndDeletedFalse(Long id);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByEmailIgnoreCaseAndDeletedFalse(String email);

    boolean existsByEmailIgnoreCaseAndDeletedFalseAndIdNot(String email, Long id);

    boolean existsByPhoneAndDeletedFalse(String phone);

    boolean existsByPhoneAndDeletedFalseAndIdNot(String phone, Long id);

    @Query("""
            SELECT t FROM Trainer t
            WHERE t.deleted = false
              AND (:status IS NULL OR t.status = :status)
              AND (:specialty IS NULL OR (t.specialties IS NOT NULL AND LOWER(t.specialties) LIKE LOWER(CONCAT('%', :specialty, '%'))))
              AND (:keyword IS NULL
                   OR LOWER(t.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR (t.nickname IS NOT NULL AND LOWER(t.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')))
                   OR LOWER(t.code) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR (t.email IS NOT NULL AND LOWER(t.email) LIKE LOWER(CONCAT('%', :keyword, '%')))
                   OR (t.phone IS NOT NULL AND t.phone LIKE CONCAT('%', :keyword, '%')))
            """)
    Page<Trainer> searchTrainers(
            @Param("keyword") String keyword,
            @Param("specialty") String specialty,
            @Param("status") TrainerStatus status,
            Pageable pageable
    );

    @Query(value = "SELECT COUNT(*) FROM schedules WHERE trainer_id = :trainerId AND status = 'SCHEDULED' AND end_time > SYSDATETIME()", nativeQuery = true)
    long countUpcomingScheduledByTrainerId(@Param("trainerId") Long trainerId);

    @Query(value = """
            SELECT s.id, s.title, r.name, s.start_time, s.end_time, s.capacity, s.booked_count, s.status
            FROM schedules s
            JOIN rooms r ON r.id = s.room_id
            WHERE s.trainer_id = :trainerId
            ORDER BY s.start_time DESC
            """, nativeQuery = true)
    List<Object[]> findTrainerScheduleRows(@Param("trainerId") Long trainerId);
}
