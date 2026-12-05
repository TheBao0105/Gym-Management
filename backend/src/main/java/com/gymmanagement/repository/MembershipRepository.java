package com.gymmanagement.repository;

import com.gymmanagement.entity.Membership;
import com.gymmanagement.enums.MembershipStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, Long> {

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("SELECT m FROM Membership m WHERE m.id = :id")
        Optional<Membership> findByIdForUpdate(@Param("id") Long id);

        @Query("""
                        SELECT m FROM Membership m
                        JOIN FETCH m.member mb
                        JOIN FETCH mb.user u
                        JOIN FETCH m.gymPackage p
                        WHERE m.id = :id
                        """)
        Optional<Membership> findByIdWithDetails(@Param("id") Long id);

        boolean existsByMemberIdAndStatus(Long memberId, MembershipStatus status);

        @Query("""
                        SELECT m FROM Membership m
                        JOIN FETCH m.member mb
                        JOIN FETCH mb.user u
                        JOIN FETCH m.gymPackage p
                        WHERE m.member.id = :memberId
                          AND m.status = com.gymmanagement.enums.MembershipStatus.ACTIVE
                          AND m.startDate IS NOT NULL
                          AND m.startDate <= :today
                          AND m.endDate IS NOT NULL
                          AND m.endDate >= :today
                        ORDER BY m.startDate ASC, m.endDate ASC
                        """)
        List<Membership> findActiveByMemberId(@Param("memberId") Long memberId, @Param("today") LocalDate today);

        @Query("""
                        SELECT m FROM Membership m
                        JOIN FETCH m.member mb
                        JOIN FETCH mb.user u
                        JOIN FETCH m.gymPackage p
                        WHERE m.member.id = :memberId
                          AND m.status = com.gymmanagement.enums.MembershipStatus.ACTIVE
                          AND m.endDate IS NOT NULL
                          AND m.endDate >= :today
                        ORDER BY m.endDate DESC
                        """)
        List<Membership> findUnexpiredActiveByMemberId(@Param("memberId") Long memberId,
                        @Param("today") LocalDate today);

        @Query(value = """
                        SELECT m FROM Membership m
                        JOIN FETCH m.member mb
                        JOIN FETCH mb.user u
                        JOIN FETCH m.gymPackage p
                        WHERE (:memberId IS NULL OR mb.id = :memberId)
                          AND (:status IS NULL OR m.status = :status)
                          AND (:keyword IS NULL
                               OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                               OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                               OR LOWER(m.packageName) LIKE LOWER(CONCAT('%', :keyword, '%')))
                        """, countQuery = """
                        SELECT COUNT(m) FROM Membership m
                        JOIN m.member mb
                        JOIN mb.user u
                        WHERE (:memberId IS NULL OR mb.id = :memberId)
                          AND (:status IS NULL OR m.status = :status)
                          AND (:keyword IS NULL
                               OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                               OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                               OR LOWER(m.packageName) LIKE LOWER(CONCAT('%', :keyword, '%')))
                        """)
        Page<Membership> searchMemberships(
                        @Param("keyword") String keyword,
                        @Param("memberId") Long memberId,
                        @Param("status") MembershipStatus status,
                        Pageable pageable);

        @Modifying
        @Query("""
                        UPDATE Membership m
                        SET m.status = com.gymmanagement.enums.MembershipStatus.EXPIRED,
                            m.updatedAt = :now
                        WHERE m.status = com.gymmanagement.enums.MembershipStatus.ACTIVE
                          AND m.endDate IS NOT NULL
                          AND m.endDate < :today
                        """)
        int expireOverdueMemberships(@Param("today") LocalDate today, @Param("now") LocalDateTime now);
}
