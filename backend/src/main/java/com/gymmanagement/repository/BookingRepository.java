package com.gymmanagement.repository;

import com.gymmanagement.entity.Booking;
import com.gymmanagement.enums.BookingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    boolean existsByBookingCode(String bookingCode);

    @Query("""
            SELECT b FROM Booking b
            JOIN FETCH b.member mb
            JOIN FETCH mb.user u
            JOIN FETCH b.schedule s
            JOIN FETCH s.room r
            LEFT JOIN FETCH s.trainer t
            WHERE b.id = :id
            """)
    Optional<Booking> findByIdWithDetails(@Param("id") Long id);

    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.member.id = :memberId
              AND b.schedule.id = :scheduleId
              AND b.status IN (
                  com.gymmanagement.enums.BookingStatus.BOOKED,
                  com.gymmanagement.enums.BookingStatus.COMPLETED,
                  com.gymmanagement.enums.BookingStatus.NO_SHOW
              )
            """)
    boolean existsActiveBookingForMemberAndSchedule(@Param("memberId") Long memberId, @Param("scheduleId") Long scheduleId);

    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            JOIN b.schedule s
            WHERE b.member.id = :memberId
              AND b.status = com.gymmanagement.enums.BookingStatus.BOOKED
              AND s.status = com.gymmanagement.enums.ScheduleStatus.SCHEDULED
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            """)
    boolean existsOverlappingTimeBookingForMember(
            @Param("memberId") Long memberId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime
    );

    List<Booking> findByScheduleIdAndStatus(Long scheduleId, BookingStatus status);

    @Query(
            value = """
                    SELECT b FROM Booking b
                    JOIN FETCH b.member mb
                    JOIN FETCH mb.user u
                    JOIN FETCH b.schedule s
                    JOIN FETCH s.room r
                    LEFT JOIN FETCH s.trainer t
                    WHERE (:memberId IS NULL OR mb.id = :memberId)
                      AND (:scheduleId IS NULL OR s.id = :scheduleId)
                      AND (:status IS NULL OR b.status = :status)
                      AND (:keyword IS NULL
                           OR LOWER(b.bookingCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(s.title) LIKE LOWER(CONCAT('%', :keyword, '%')))
                    """,
            countQuery = """
                    SELECT COUNT(b) FROM Booking b
                    JOIN b.member mb
                    JOIN mb.user u
                    JOIN b.schedule s
                    WHERE (:memberId IS NULL OR mb.id = :memberId)
                      AND (:scheduleId IS NULL OR s.id = :scheduleId)
                      AND (:status IS NULL OR b.status = :status)
                      AND (:keyword IS NULL
                           OR LOWER(b.bookingCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(s.title) LIKE LOWER(CONCAT('%', :keyword, '%')))
                    """
    )
    Page<Booking> searchBookings(
            @Param("keyword") String keyword,
            @Param("memberId") Long memberId,
            @Param("scheduleId") Long scheduleId,
            @Param("status") BookingStatus status,
            Pageable pageable
    );
}
