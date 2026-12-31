package com.gymmanagement.repository.staff;

import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.enums.staff.TrainerStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TrainerRepository extends JpaRepository<Trainer, Long> {

    List<Trainer> findByStatusAndDeletedFalseOrderByFullNameAsc(TrainerStatus status);

    Optional<Trainer> findByIdAndDeletedFalse(Long id);

    Optional<Trainer> findByUserIdAndDeletedFalse(Long userId);

    @Query("""
            SELECT COUNT(b) FROM Booking b WHERE b.schedule.trainer.id = :id AND b.ptMembership IS NOT NULL
            AND b.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
            """)
    long countOpenPtSessions(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Trainer t WHERE t.id = :id AND t.deleted = false")
    Optional<Trainer> findByIdForUpdate(@Param("id") Long id);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByEmailIgnoreCaseAndDeletedFalse(String email);

    boolean existsByEmailIgnoreCaseAndDeletedFalseAndIdNot(String email, Long id);

    boolean existsByPhoneAndDeletedFalse(String phone);

    boolean existsByPhoneAndDeletedFalseAndIdNot(String phone, Long id);

    @Query("""
            SELECT t FROM Trainer t
            WHERE t.deleted = false
              AND (:status IS NULL OR t.status = :status)
              AND (:specialty IS NULL OR (t.specialties IS NOT NULL AND LOCATE(LOWER(:specialty), COLLATE(t.specialties AS Latin1_General_100_CI_AI)) > 0))
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), COLLATE(t.fullName AS Latin1_General_100_CI_AI)) > 0
                   OR (t.nickname IS NOT NULL AND LOCATE(LOWER(:keyword), COLLATE(t.nickname AS Latin1_General_100_CI_AI)) > 0)
                   OR LOCATE(LOWER(:keyword), LOWER(t.code)) > 0
                   OR (t.email IS NOT NULL AND LOCATE(LOWER(:keyword), LOWER(t.email)) > 0)
                   OR (t.phone IS NOT NULL AND LOCATE(LOWER(:keyword), t.phone) > 0))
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
            SELECT s.id, s.title, r.name, s.start_time, s.end_time, s.capacity, s.booked_count, s.status,
                   s.personal_training
            FROM schedules s
            JOIN rooms r ON r.id = s.room_id
            WHERE s.trainer_id = :trainerId
            ORDER BY s.start_time DESC
            """, nativeQuery = true)
    List<Object[]> findTrainerScheduleRows(@Param("trainerId") Long trainerId);
}
