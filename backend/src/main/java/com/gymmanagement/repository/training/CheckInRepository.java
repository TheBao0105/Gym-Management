package com.gymmanagement.repository.training;

import com.gymmanagement.dto.response.training.CheckInResponse.PtSession;
import com.gymmanagement.entity.training.CheckIn;
import com.gymmanagement.enums.training.CheckInStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CheckInRepository extends JpaRepository<CheckIn, Long> {

    record Attendance(Long bookingId, Boolean checkedOut) {}

    // While a visit is open, match only PT sessions that ended during it. After checkout use the saved link.
    @Query("""
            SELECT c.id, b.id, s.title, s.startTime, s.endTime, b.ptReport
            FROM CheckIn c JOIN Booking b ON b.member = c.member JOIN b.schedule s
            WHERE c.id IN :ids AND s.personalTraining = true AND b.ptMembership IS NOT NULL
              AND b.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
              AND (b.ptReport IS NULL OR b.ptReport = com.gymmanagement.enums.training.BookingStatus.COMPLETED)
              AND s.status <> com.gymmanagement.enums.training.ScheduleStatus.CANCELLED
              AND (c.booking IS NULL OR c.booking = b)
              AND cast(s.startTime as LocalDate) = cast(c.checkInTime as LocalDate)
              AND c.checkInTime < s.endTime AND s.endTime <= :now
              AND ((c.status = com.gymmanagement.enums.training.CheckInStatus.CHECKED_IN AND c.checkOutTime IS NULL
                    AND (b.workoutVisitId IS NULL OR b.workoutVisitId = c.id))
                OR (c.status = com.gymmanagement.enums.training.CheckInStatus.CHECKED_OUT
                    AND b.workoutVisitId = c.id AND c.checkOutTime >= s.endTime))
            ORDER BY b.id
            """)
    List<PtSession> pendingPtSessions(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    // A linked PT checkout proves presence. Only a separate staff confirmation releases pay.
    @Query(value = """
            SELECT b.id, CAST(MAX(CASE WHEN c.status = 'CHECKED_OUT' THEN 1 ELSE 0 END) AS bit)
            FROM bookings b JOIN schedules s ON s.id = b.schedule_id
            JOIN check_ins c ON c.member_id = b.member_id AND (c.booking_id IS NULL OR c.booking_id = b.id)
            WHERE b.id IN (:ids)
              AND c.check_in_time >= CAST(s.start_time AS date) AND c.check_in_time < s.end_time
              AND c.check_in_time <= :now
              AND (b.workout_visit_id IS NULL OR b.workout_visit_id = c.id)
              AND ((c.status = 'CHECKED_IN' AND c.check_out_time IS NULL)
                OR (c.status = 'CHECKED_OUT' AND c.check_out_time > s.start_time
                    AND ((b.workout_visit_id = c.id AND (c.workout_confirmed_at IS NOT NULL
                         OR (b.pt_membership_id IS NOT NULL AND c.check_out_time >= s.end_time)))
                      OR (b.workout_visit_id IS NULL AND b.status = 'COMPLETED'))
                    AND c.check_out_time > c.check_in_time AND c.check_out_time <= :now))
            GROUP BY b.id
            """, nativeQuery = true)
    List<Attendance> findAttendance(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    @Query("""
            SELECT COUNT(c) FROM CheckIn c
            WHERE c.member.id = :memberId
              AND c.status = com.gymmanagement.enums.training.CheckInStatus.CHECKED_OUT
              AND c.workoutConfirmedAt IS NOT NULL
              AND c.checkOutTime > c.checkInTime
              AND c.checkInTime >= :start AND c.checkInTime < :end
            """)
    long countVisits(@Param("memberId") Long memberId, @Param("start") LocalDateTime start,
                     @Param("end") LocalDateTime end);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT c FROM CheckIn c
            WHERE c.id = :id
            """)
    Optional<CheckIn> findByIdForUpdate(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE CheckIn c SET c.status = com.gymmanagement.enums.training.CheckInStatus.AUTO_CLOSED
            WHERE c.status = com.gymmanagement.enums.training.CheckInStatus.CHECKED_IN
              AND c.checkOutTime IS NULL AND c.checkInTime < :startOfToday
            """)
    int closeMissedCheckouts(@Param("startOfToday") LocalDateTime startOfToday);

    @Query("""
            SELECT c FROM CheckIn c
            WHERE c.member.id = :memberId
              AND c.status = com.gymmanagement.enums.training.CheckInStatus.CHECKED_IN
              AND c.checkOutTime IS NULL
            ORDER BY c.checkInTime DESC
            """)
    List<CheckIn> findOpenCheckInsByMemberId(@Param("memberId") Long memberId);

    @Query("""
            SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END
            FROM CheckIn c
            WHERE c.member.id = :memberId
              AND c.status IN (
                  com.gymmanagement.enums.training.CheckInStatus.CHECKED_IN,
                  com.gymmanagement.enums.training.CheckInStatus.CHECKED_OUT
              )
              AND c.checkInTime > :since
            """)
    boolean existsRecentSuccessfulCheckIn(@Param("memberId") Long memberId, @Param("since") LocalDateTime since);

    String HISTORY_FILTERS = """
            WHERE (:memberId IS NULL OR mb.id = :memberId)
              AND (:status IS NULL OR c.status = :status)
              AND (:successfulOnly = false OR c.status <> com.gymmanagement.enums.training.CheckInStatus.DENIED)
              AND (:fromTime IS NULL OR c.checkInTime >= :fromTime)
              AND (:toTime IS NULL OR c.checkInTime <= :toTime)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), LOWER(mb.memberCode)) > 0
                   OR LOCATE(LOWER(:keyword), COLLATE(u.fullName AS Latin1_General_100_CI_AI)) > 0)
            """;

    @Query(
            value = """
                    SELECT c FROM CheckIn c
                    JOIN FETCH c.member mb
                    JOIN FETCH mb.user u
                    LEFT JOIN FETCH c.membership ms
                    LEFT JOIN FETCH c.booking
                    """ + HISTORY_FILTERS,
            countQuery = """
                    SELECT COUNT(c) FROM CheckIn c
                    JOIN c.member mb
                    JOIN mb.user u
                    """ + HISTORY_FILTERS
    )
    Page<CheckIn> searchCheckIns(
            @Param("keyword") String keyword,
            @Param("memberId") Long memberId,
            @Param("status") CheckInStatus status,
            @Param("successfulOnly") boolean successfulOnly,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            Pageable pageable
    );
}
