package com.gymmanagement.repository;

import com.gymmanagement.entity.Member;
import com.gymmanagement.enums.Gender;
import com.gymmanagement.enums.MemberStatus;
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

    @Query("SELECT m FROM Member m JOIN FETCH m.user WHERE m.id = :id AND m.deleted = false")
    Optional<Member> findByIdWithUser(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Member m JOIN FETCH m.user WHERE m.id = :id AND m.deleted = false")
    Optional<Member> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT m FROM Member m JOIN FETCH m.user WHERE m.user.id = :userId AND m.deleted = false")
    Optional<Member> findByUserIdWithUser(@Param("userId") Long userId);

    @Query("SELECT m FROM Member m JOIN FETCH m.user WHERE m.checkinToken = :token AND m.deleted = false")
    Optional<Member> findByCheckinTokenWithUser(@Param("token") String token);

    @Query("SELECT m.id FROM Member m WHERE m.checkinToken = :token AND m.deleted = false")
    Optional<Long> findIdByCheckinToken(@Param("token") String token);

    @Query("SELECT m FROM Member m JOIN FETCH m.user WHERE UPPER(m.memberCode) = UPPER(:code) AND m.deleted = false")
    Optional<Member> findByMemberCodeWithUser(@Param("code") String code);

    @Query("SELECT m.id FROM Member m WHERE UPPER(m.memberCode) = UPPER(:code) AND m.deleted = false")
    Optional<Long> findIdByMemberCodeIgnoreCase(@Param("code") String code);

    @Query(
            value = """
                    SELECT m FROM Member m
                    JOIN FETCH m.user u
                    WHERE m.deleted = false
                      AND (:status IS NULL OR m.status = :status)
                      AND (:gender IS NULL OR m.gender = :gender)
                      AND (:keyword IS NULL
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(m.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (u.phone IS NOT NULL AND u.phone LIKE CONCAT('%', :keyword, '%')))
                    """,
            countQuery = """
                    SELECT COUNT(m) FROM Member m
                    JOIN m.user u
                    WHERE m.deleted = false
                      AND (:status IS NULL OR m.status = :status)
                      AND (:gender IS NULL OR m.gender = :gender)
                      AND (:keyword IS NULL
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(m.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (u.phone IS NOT NULL AND u.phone LIKE CONCAT('%', :keyword, '%')))
                    """
    )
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
              AND start_date IS NOT NULL AND start_date <= CAST(SYSDATETIME() AS DATE)
              AND end_date IS NOT NULL AND end_date >= CAST(SYSDATETIME() AS DATE)
            """, nativeQuery = true)
    long countActiveMemberships(@Param("memberId") Long memberId);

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