package com.gymmanagement.repository;

import com.gymmanagement.entity.Schedule;
import com.gymmanagement.enums.ScheduleStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    @Query("""
            SELECT s FROM Schedule s
            JOIN FETCH s.room r
            LEFT JOIN FETCH s.trainer t
            WHERE s.id = :id
            """)
    Optional<Schedule> findByIdWithDetails(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Schedule s WHERE s.id = :id")
    Optional<Schedule> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM Schedule s
            WHERE s.room.id = :roomId
              AND s.status = com.gymmanagement.enums.ScheduleStatus.SCHEDULED
              AND (:excludeId IS NULL OR s.id <> :excludeId)
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            """)
    boolean existsOverlappingRoomSchedule(
            @Param("roomId") Long roomId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("excludeId") Long excludeId
    );

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM Schedule s
            WHERE s.trainer.id = :trainerId
              AND s.status = com.gymmanagement.enums.ScheduleStatus.SCHEDULED
              AND (:excludeId IS NULL OR s.id <> :excludeId)
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            """)
    boolean existsOverlappingTrainerSchedule(
            @Param("trainerId") Long trainerId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("excludeId") Long excludeId
    );

    @Query(
            value = """
                    SELECT s FROM Schedule s
                    JOIN FETCH s.room r
                    LEFT JOIN FETCH s.trainer t
                    WHERE (:roomId IS NULL OR r.id = :roomId)
                      AND (:trainerId IS NULL OR t.id = :trainerId)
                      AND (:status IS NULL OR s.status = :status)
                      AND (:fromTime IS NULL OR s.startTime >= :fromTime)
                      AND (:toTime IS NULL OR s.endTime <= :toTime)
                      AND (:keyword IS NULL
                           OR LOWER(s.title) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (s.category IS NOT NULL AND LOWER(s.category) LIKE LOWER(CONCAT('%', :keyword, '%'))))
                    """,
            countQuery = """
                    SELECT COUNT(s) FROM Schedule s
                    JOIN s.room r
                    LEFT JOIN s.trainer t
                    WHERE (:roomId IS NULL OR r.id = :roomId)
                      AND (:trainerId IS NULL OR t.id = :trainerId)
                      AND (:status IS NULL OR s.status = :status)
                      AND (:fromTime IS NULL OR s.startTime >= :fromTime)
                      AND (:toTime IS NULL OR s.endTime <= :toTime)
                      AND (:keyword IS NULL
                           OR LOWER(s.title) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (s.category IS NOT NULL AND LOWER(s.category) LIKE LOWER(CONCAT('%', :keyword, '%'))))
                    """
    )
    Page<Schedule> searchSchedules(
            @Param("keyword") String keyword,
            @Param("roomId") Long roomId,
            @Param("trainerId") Long trainerId,
            @Param("status") ScheduleStatus status,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            Pageable pageable
    );
}
