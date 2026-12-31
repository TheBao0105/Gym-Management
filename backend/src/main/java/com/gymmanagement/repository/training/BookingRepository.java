package com.gymmanagement.repository.training;

import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.enums.training.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("""
        select b from Booking b join fetch b.schedule s
        where b.member.id=:member and b.status=com.gymmanagement.enums.training.BookingStatus.BOOKED
        and s.status=com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED and s.startTime>=:from
        order by s.id
        """)
    List<Booking> upcoming(@Param("member") Long member, @Param("from") LocalDateTime from);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.member m JOIN FETCH m.user
            JOIN FETCH b.schedule s JOIN FETCH s.room LEFT JOIN FETCH s.trainer
            LEFT JOIN FETCH b.ptMembership LEFT JOIN FETCH b.groupMembership
            WHERE m.id = :member AND b.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
              AND s.status = com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED AND s.startTime > :now
            ORDER BY s.startTime, b.id
            """)
    Page<Booking> upcomingForDashboard(@Param("member") Long member, @Param("now") LocalDateTime now,
                                       Pageable pageable);

    @Query("""
        select b from Booking b join fetch b.schedule s join fetch b.ptMembership m
        where b.member.id=:member and b.status=com.gymmanagement.enums.training.BookingStatus.BOOKED
        and s.personalTraining=true and s.status=com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED
        and s.startTime>=:start and s.startTime<:end order by s.startTime
        """)
    List<Booking> ptOnDay(@Param("member") Long member, @Param("start") LocalDateTime start,
                          @Param("end") LocalDateTime end);

    boolean existsByBookingCode(String bookingCode);

    record VisitSession(Long id, String title, LocalDateTime startTime, LocalDateTime endTime) {}

    @Query("""
            SELECT b.id, s.title, s.startTime, s.endTime FROM Booking b JOIN b.schedule s
            WHERE b.member.id = :member AND b.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
              AND s.personalTraining = false AND b.workoutVisitId IS NULL AND b.ptReport IS NULL
              AND s.status <> com.gymmanagement.enums.training.ScheduleStatus.CANCELLED
              AND (:booking IS NULL OR b.id = :booking)
              AND s.startTime >= :day AND s.endTime > :arrival AND s.endTime <= :now
            ORDER BY s.startTime, b.id
            """)
    List<VisitSession> finishedDuringVisit(@Param("member") Long member, @Param("booking") Long booking,
            @Param("day") LocalDateTime day, @Param("arrival") LocalDateTime arrival, @Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Booking> findByWorkoutVisitIdOrderById(Long workoutVisitId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT b FROM Booking b JOIN FETCH b.schedule s JOIN FETCH b.member m JOIN FETCH m.user
            LEFT JOIN FETCH b.ptMembership
            WHERE s.trainer.id = :trainer AND s.startTime >= :start AND s.startTime < :end
            AND b.status <> com.gymmanagement.enums.training.BookingStatus.CANCELLED ORDER BY s.startTime, b.id
            """)
    List<Booking> findTeachingRoster(@Param("trainer") Long trainer, @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    String SELECT_WITH_DETAILS = """
            SELECT b FROM Booking b
            JOIN FETCH b.member mb
            JOIN FETCH mb.user u
            JOIN FETCH b.schedule s
            JOIN FETCH s.room r
            LEFT JOIN FETCH s.trainer t
            """;

    @Query(SELECT_WITH_DETAILS + """
            WHERE b.id = :id
            """)
    Optional<Booking> findByIdWithDetails(@Param("id") Long id);

    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.member.id = :memberId
              AND b.schedule.id = :scheduleId
              AND b.status IN (
                  com.gymmanagement.enums.training.BookingStatus.BOOKED,
                  com.gymmanagement.enums.training.BookingStatus.COMPLETED,
                  com.gymmanagement.enums.training.BookingStatus.NO_SHOW
              )
            """)
    boolean existsActiveBookingForMemberAndSchedule(@Param("memberId") Long memberId, @Param("scheduleId") Long scheduleId);

    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            JOIN b.schedule s
            WHERE b.member.id = :memberId
              AND b.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
              AND s.status = com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            """)
    boolean existsOverlappingTimeBookingForMember(
            @Param("memberId") Long memberId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime
    );

    @Query(value = """
            SELECT COUNT(*) FROM bookings b JOIN schedules s ON s.id=b.schedule_id
            WHERE b.member_id=:member AND b.status='BOOKED' AND s.status<>'CANCELLED'
              AND (b.pt_membership_id=:pass OR b.group_membership_id=:pass
                   OR (b.group_membership_id IS NULL AND b.pt_membership_id IS NULL))
              AND s.start_time<=:through
            """, nativeQuery = true)
    long unresolvedForPass(@Param("member") Long member, @Param("pass") Long pass, @Param("through") LocalDateTime through);

    List<Booking> findByScheduleIdAndStatus(Long scheduleId, BookingStatus status);

    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END FROM Booking b
            WHERE b.schedule.id = :scheduleId AND b.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
              AND NOT EXISTS (
                  SELECT m.id FROM Membership m WHERE m.member = b.member
                    AND (b.ptMembership = m OR (b.ptMembership IS NULL AND m.ptOnly = false
                         AND (b.groupMembership IS NULL OR b.groupMembership = m)))
                    AND m.status = com.gymmanagement.enums.membership.MembershipStatus.ACTIVE
                    AND :day BETWEEN m.startDate AND m.endDate
              AND (m.frozenUntil IS NULL OR m.frozenUntil < :day)
              )
            """)
    boolean hasBookingWithoutValidMembership(@Param("scheduleId") Long scheduleId, @Param("day") LocalDate day);

    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END FROM Booking b
            WHERE b.schedule.id = :scheduleId AND b.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
              AND EXISTS (
                  SELECT other.id FROM Booking other JOIN other.schedule s
                  WHERE other.member = b.member AND s.id <> :scheduleId
                    AND other.status = com.gymmanagement.enums.training.BookingStatus.BOOKED
                    AND s.status = com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED
                    AND s.startTime < :endTime AND s.endTime > :startTime
              )
            """)
    boolean hasConflictingMemberBooking(@Param("scheduleId") Long scheduleId,
                                        @Param("startTime") LocalDateTime startTime,
                                        @Param("endTime") LocalDateTime endTime);

    String ATTENDANCE_FILTER = """
            AND (:ended IS NULL OR (
                b.status=com.gymmanagement.enums.training.BookingStatus.BOOKED AND s.endTime <= :ended
                AND (s.personalTraining=false OR b.ptReport IS NOT NULL)))
            """;

    String SEARCH_FILTERS = """
            WHERE (:memberId IS NULL OR mb.id = :memberId)
              AND (:scheduleId IS NULL OR s.id = :scheduleId)
            """ + ATTENDANCE_FILTER + """
              AND (:status IS NULL OR b.status = :status)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), LOWER(b.bookingCode)) > 0
                   OR LOCATE(LOWER(:keyword), COLLATE(u.fullName AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(mb.memberCode)) > 0
                   OR LOCATE(LOWER(:keyword), COLLATE(s.title AS Latin1_General_100_CI_AI)) > 0)
            """;

    @Query(value = SELECT_WITH_DETAILS + """
            LEFT JOIN FETCH b.ptMembership LEFT JOIN FETCH b.groupMembership
            """ + SEARCH_FILTERS,
            countQuery = """
                    SELECT COUNT(b) FROM Booking b
                    JOIN b.member mb
                    JOIN mb.user u
                    JOIN b.schedule s
                    """ + SEARCH_FILTERS)
    Page<Booking> searchFiltered(
            @Param("keyword") String keyword,
            @Param("memberId") Long memberId,
            @Param("scheduleId") Long scheduleId,
            @Param("status") BookingStatus status, @Param("ended") LocalDateTime ended,
            Pageable pageable
    );

    default Page<Booking> searchBookings(String keyword, Long memberId, Long scheduleId, BookingStatus status,
                                         Pageable pageable) {
        return searchFiltered(keyword, memberId, scheduleId, status, null, pageable);
    }
}
