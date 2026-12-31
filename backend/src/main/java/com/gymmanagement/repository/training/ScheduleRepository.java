package com.gymmanagement.repository.training;

import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.staff.TrainerLevel;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.enums.training.ScheduleStatus;
import java.util.Arrays;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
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
            SELECT s FROM Schedule s JOIN FETCH s.room WHERE s.trainer.id = :trainer
            AND s.startTime >= :start AND s.startTime < :end ORDER BY s.startTime, s.id
            """)
    List<Schedule> teachingCalendar(@Param("trainer") Long trainer, @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT s FROM Schedule s WHERE s.status = com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED
              AND (s.room.id = :room OR s.trainer.id = :trainer)
              AND s.startTime < :end AND s.endTime > :start
            """)
    List<Schedule> findOccupiedSlots(@Param("room") Long roomId, @Param("trainer") Long trainerId,
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    String OVERLAP_FILTER = """
              AND s.status = com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED
              AND (:excludeId IS NULL OR s.id <> :excludeId)
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            """;

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM Schedule s
            WHERE s.room.id = :roomId
            """ + OVERLAP_FILTER)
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
            """ + OVERLAP_FILTER)
    boolean existsOverlappingTrainerSchedule(
            @Param("trainerId") Long trainerId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("excludeId") Long excludeId
    );

    String SEARCH_FILTERS = """
            WHERE (:roomId IS NULL OR r.id = :roomId)
              AND (:trainerId IS NULL OR t.id = :trainerId)
              AND (:status IS NULL OR s.status = :status)
              AND (:fromTime IS NULL OR s.startTime >= :fromTime)
              AND (:toTime IS NULL OR s.startTime < :toTime)
              AND (:unrestricted = true OR (r.roomType IN :roomTypes
                   AND ((s.personalTraining = false AND :groups = true)
                    OR (s.personalTraining = true AND t.trainerLevel IN :levels))))
              AND (:packageId IS NULL OR s.personalTraining=false OR t.allPtPackages=true
                   OR :packageId MEMBER OF t.ptPackageIds)
              AND (:personalTraining IS NULL OR s.personalTraining = :personalTraining)
              AND (:availableAfter IS NULL OR (s.startTime > :availableAfter AND s.bookedCount < s.capacity
                   AND s.status = com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED
                   AND (s.personalTraining = false OR (t.sessionRate IS NOT NULL AND t.activeLoginCount=1
                       AND t.deleted=false AND t.status=com.gymmanagement.enums.staff.TrainerStatus.ACTIVE))))
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), COLLATE(s.title AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), COLLATE(s.category AS Latin1_General_100_CI_AI)) > 0)
            """;

    @Query(value = "SELECT s FROM Schedule s JOIN FETCH s.room r LEFT JOIN FETCH s.trainer t " + SEARCH_FILTERS,
            countQuery = "SELECT COUNT(s) FROM Schedule s JOIN s.room r LEFT JOIN s.trainer t " + SEARCH_FILTERS)
    Page<Schedule> searchEligible(
            @Param("keyword") String keyword,
            @Param("roomId") Long roomId,
            @Param("trainerId") Long trainerId,
            @Param("status") ScheduleStatus status,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("personalTraining") Boolean personalTraining,
            @Param("availableAfter") LocalDateTime availableAfter,
            @Param("packageId") Long packageId,
            @Param("unrestricted") boolean unrestricted,
            @Param("roomTypes") List<RoomType> roomTypes,
            @Param("groups") boolean groups,
            @Param("levels") List<TrainerLevel> levels,
            Pageable pageable
    );

    default Page<Schedule> searchSchedules(String keyword, Long roomId, Long trainerId, ScheduleStatus status,
            LocalDateTime from, LocalDateTime to, Boolean personal, LocalDateTime availableAfter, Pageable pageable) {
        return searchByTier(keyword, roomId, trainerId, status, from, to, personal, availableAfter, null, null, pageable);
    }

    default Page<Schedule> searchByTier(String keyword, Long roomId, Long trainerId, ScheduleStatus status,
            LocalDateTime from, LocalDateTime to, Boolean personal, LocalDateTime availableAfter,
            PackageCategory tier, Long packageId, Pageable pageable) {
        PackageCategory access = tier == null ? PackageCategory.DIAMOND : tier;
        return searchEligible(keyword, roomId, trainerId, status, from, to, personal, availableAfter, packageId,
                tier == null, access.rooms().stream().filter(t -> t != RoomType.SAUNA).toList(), access.allowsGroups(),
                Arrays.stream(TrainerLevel.values()).filter(access::allowsTrainer).toList(), pageable);
    }

    @Query("select s from Schedule s where s.trainer.id=:trainer and s.endTime>:now and s.status=com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED")
    List<Schedule> upcomingForTrainer(@Param("trainer") Long trainer, @Param("now") LocalDateTime now);

    @Query("select s from Schedule s where s.seriesId=:series and s.startTime>=:from and s.status=com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED order by s.startTime")
    List<Schedule> upcomingSeries(@Param("series") String series, @Param("from") LocalDateTime from);
}
