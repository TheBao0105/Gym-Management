package com.gymmanagement.repository.membership;

import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.membership.MemberStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {
    Optional<Member> findByUserId(Long userId);
    boolean existsByUserId(Long userId);
    boolean existsByMemberCode(String memberCode);
    boolean existsByMemberCodeIgnoreCase(String memberCode);
    boolean existsByCheckinToken(String checkinToken);

    String BY_ID_WITH_USER = "SELECT m FROM Member m JOIN FETCH m.user WHERE m.id = :id AND m.deleted = false";
    String BY_USER_ID_WITH_USER = "SELECT m FROM Member m JOIN FETCH m.user WHERE m.user.id = :userId AND m.deleted = false";

    @Query(BY_ID_WITH_USER)
    Optional<Member> findByIdWithUser(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(BY_ID_WITH_USER)
    Optional<Member> findByIdForUpdate(@Param("id") Long id);

    @Query(BY_USER_ID_WITH_USER)
    Optional<Member> findByUserIdWithUser(@Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(BY_USER_ID_WITH_USER)
    Optional<Member> findByUserIdForUpdate(@Param("userId") Long userId);

    @Query("SELECT m.id FROM Member m WHERE m.checkinToken = :token AND m.deleted = false")
    Optional<Long> findIdByCheckinToken(@Param("token") String token);

    @Query("SELECT m FROM Member m JOIN FETCH m.user WHERE UPPER(m.memberCode) = UPPER(:code) AND m.deleted = false")
    Optional<Member> findByMemberCodeWithUser(@Param("code") String code);

    @Query("SELECT m.id FROM Member m WHERE UPPER(m.memberCode) = UPPER(:code) AND m.deleted = false")
    Optional<Long> findIdByMemberCodeIgnoreCase(@Param("code") String code);

    String SEARCH_FILTERS = """
            WHERE m.deleted = false
              AND (:status IS NULL OR m.status = :status)
              AND (:gender IS NULL OR m.gender = :gender)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), COLLATE(u.fullName AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(u.email)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(m.memberCode)) > 0
                   OR (u.phone IS NOT NULL AND LOCATE(LOWER(:keyword), u.phone) > 0))
            """;

    @Query(value = """
            SELECT m FROM Member m
            JOIN FETCH m.user u
            """ + SEARCH_FILTERS,
            countQuery = """
                    SELECT COUNT(m) FROM Member m
                    JOIN m.user u
                    """ + SEARCH_FILTERS)
    Page<Member> searchMembers(
            @Param("keyword") String keyword,
            @Param("status") MemberStatus status,
            @Param("gender") Gender gender,
            Pageable pageable
    );

    @Query(value = """
            SELECT COUNT(*) FROM memberships
            WHERE member_id = :memberId
              AND status = 'ACTIVE'
              AND :today BETWEEN start_date AND end_date
            """, nativeQuery = true)
    long countActiveMemberships(@Param("memberId") Long memberId, @Param("today") LocalDate today);

    @Query("SELECT COUNT(ms)>0 FROM Membership ms WHERE ms.member.id=:memberId " +
            "AND ms.status=com.gymmanagement.enums.membership.MembershipStatus.ACTIVE AND ms.startDate>:today")
    boolean hasScheduledMembership(@Param("memberId") Long memberId, @Param("today") LocalDate today);

    @Query(value = "SELECT COUNT(*) FROM memberships WHERE member_id = :memberId", nativeQuery = true)
    long countTotalMemberships(@Param("memberId") Long memberId);

    @Query(value = """
            SELECT member_id,
                   COUNT(*) AS total_count,
                   SUM(CASE WHEN status = 'ACTIVE'
                             AND start_date IS NOT NULL AND start_date <= :today
                             AND end_date IS NOT NULL AND end_date >= :today
                            THEN 1 ELSE 0 END) AS active_count
            FROM memberships
            WHERE member_id IN (:memberIds)
            GROUP BY member_id
            """, nativeQuery = true)
    List<Object[]> summarizeMembershipsByMemberIds(
            @Param("memberIds") Collection<Long> memberIds,
            @Param("today") LocalDate today
    );
}
