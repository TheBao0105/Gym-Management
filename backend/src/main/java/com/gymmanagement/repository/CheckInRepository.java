package com.gymmanagement.repository;

import com.gymmanagement.entity.CheckIn;
import com.gymmanagement.enums.CheckInStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CheckInRepository extends JpaRepository<CheckIn, Long> {

    @Query("""
            SELECT c FROM CheckIn c
            JOIN FETCH c.member mb
            JOIN FETCH mb.user u
            LEFT JOIN FETCH c.membership ms
            WHERE c.id = :id
            """)
    Optional<CheckIn> findByIdWithDetails(@Param("id") Long id);

    @Query("""
            SELECT c FROM CheckIn c
            WHERE c.member.id = :memberId
              AND c.status = com.gymmanagement.enums.CheckInStatus.CHECKED_IN
              AND c.checkOutTime IS NULL
            ORDER BY c.checkInTime DESC
            """)
    List<CheckIn> findOpenCheckInsByMemberId(@Param("memberId") Long memberId);

    @Query("""
            SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END
            FROM CheckIn c
            WHERE c.member.id = :memberId
              AND c.status IN (
                  com.gymmanagement.enums.CheckInStatus.CHECKED_IN,
                  com.gymmanagement.enums.CheckInStatus.CHECKED_OUT
              )
              AND c.checkInTime >= :since
            """)
    boolean existsRecentSuccessfulCheckIn(@Param("memberId") Long memberId, @Param("since") LocalDateTime since);

    @Query(
            value = """
                    SELECT c FROM CheckIn c
                    JOIN FETCH c.member mb
                    JOIN FETCH mb.user u
                    LEFT JOIN FETCH c.membership ms
                    WHERE (:memberId IS NULL OR mb.id = :memberId)
                      AND (:status IS NULL OR c.status = :status)
                      AND (:fromTime IS NULL OR c.checkInTime >= :fromTime)
                      AND (:toTime IS NULL OR c.checkInTime <= :toTime)
                      AND (:keyword IS NULL
                           OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')))
                    """,
            countQuery = """
                    SELECT COUNT(c) FROM CheckIn c
                    JOIN c.member mb
                    JOIN mb.user u
                    WHERE (:memberId IS NULL OR mb.id = :memberId)
                      AND (:status IS NULL OR c.status = :status)
                      AND (:fromTime IS NULL OR c.checkInTime >= :fromTime)
                      AND (:toTime IS NULL OR c.checkInTime <= :toTime)
                      AND (:keyword IS NULL
                           OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')))
                    """
    )
    Page<CheckIn> searchCheckIns(
            @Param("keyword") String keyword,
            @Param("memberId") Long memberId,
            @Param("status") CheckInStatus status,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            Pageable pageable
    );
}
