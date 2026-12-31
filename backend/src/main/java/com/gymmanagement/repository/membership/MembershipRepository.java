package com.gymmanagement.repository.membership;

import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.enums.membership.MembershipStatus;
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

        boolean existsByRenewedFromIdAndUpgradeCreditIsNotNullAndStatus(Long sourceId, MembershipStatus status);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("SELECT m FROM Membership m WHERE m.id = :id")
        Optional<Membership> findByIdForUpdate(@Param("id") Long id);

        String SELECT_WITH_MEMBER_AND_PACKAGE = """
                        SELECT m FROM Membership m
                        JOIN FETCH m.member mb
                        JOIN FETCH mb.user u
                        JOIN FETCH m.gymPackage p
                        """;

        @Query(SELECT_WITH_MEMBER_AND_PACKAGE + """
                        LEFT JOIN FETCH m.createdBy
                        WHERE m.id = :id
                        """)
        Optional<Membership> findByIdWithDetails(@Param("id") Long id);

        boolean existsByMemberIdAndStatus(Long memberId, MembershipStatus status);

        @Query("""
                SELECT COUNT(m) > 0 FROM Membership m
                WHERE m.member.id = :memberId AND m.endDate < :today AND m.startDate IS NOT NULL
                  AND m.status IN (com.gymmanagement.enums.membership.MembershipStatus.ACTIVE,
                                   com.gymmanagement.enums.membership.MembershipStatus.EXPIRED)
                """)
        boolean hasExpiredPass(@Param("memberId") Long memberId, @Param("today") LocalDate today);

        @Query("""
                SELECT m.id FROM Membership m
                WHERE m.status = com.gymmanagement.enums.membership.MembershipStatus.PENDING
                  AND m.orderExpiresAt <= :now
                  AND (:memberId IS NULL OR m.member.id = :memberId)
                ORDER BY m.id
                """)
        List<Long> findOverdueOrderIds(@Param("now") LocalDateTime now, @Param("memberId") Long memberId);

        @Query(SELECT_WITH_MEMBER_AND_PACKAGE + """
                        WHERE m.member.id = :memberId
                          AND m.status = com.gymmanagement.enums.membership.MembershipStatus.ACTIVE
                          AND m.startDate IS NOT NULL
                          AND m.startDate <= :today
                          AND m.endDate IS NOT NULL
                          AND m.endDate >= :today
                        ORDER BY m.startDate ASC, m.endDate ASC
                        """)
        List<Membership> findActiveByMemberId(@Param("memberId") Long memberId, @Param("today") LocalDate today);

        @Query(SELECT_WITH_MEMBER_AND_PACKAGE + """
                        WHERE m.member.id = :memberId
                          AND m.status = com.gymmanagement.enums.membership.MembershipStatus.ACTIVE
                          AND m.endDate IS NOT NULL
                          AND m.endDate >= :today
                        ORDER BY m.endDate DESC
                        """)
        List<Membership> findUnexpiredActiveByMemberId(@Param("memberId") Long memberId,
                        @Param("today") LocalDate today);

        String SEARCH_FILTERS = """
                        WHERE (:memberId IS NULL OR mb.id = :memberId)
                          AND (:packageId IS NULL OR m.gymPackage.id = :packageId)
                          AND (:status IS NULL OR m.status = :status)
                          AND (:cancellationRequested = false OR (m.cancellationRequestedAt IS NOT NULL
                               AND m.status = com.gymmanagement.enums.membership.MembershipStatus.ACTIVE))
                          AND (:keyword IS NULL
                               OR LOCATE(LOWER(:keyword), COLLATE(u.fullName AS Latin1_General_100_CI_AI)) > 0
                               OR LOCATE(LOWER(:keyword), LOWER(mb.memberCode)) > 0
                               OR LOCATE(LOWER(:keyword), COLLATE(m.packageName AS Latin1_General_100_CI_AI)) > 0)
                        """;

        @Query(value = SELECT_WITH_MEMBER_AND_PACKAGE + """
                        LEFT JOIN FETCH m.createdBy
                        """ + SEARCH_FILTERS,
                countQuery = """
                        SELECT COUNT(m) FROM Membership m
                        JOIN m.member mb
                        JOIN mb.user u
                        """ + SEARCH_FILTERS)
        Page<Membership> searchMemberships(
                        @Param("keyword") String keyword,
                        @Param("memberId") Long memberId,
                        @Param("packageId") Long packageId,
                        @Param("status") MembershipStatus status,
                        @Param("cancellationRequested") boolean cancellationRequested,
                        Pageable pageable);

        @Modifying
        @Query("""
                        UPDATE Membership m
                        SET m.status = com.gymmanagement.enums.membership.MembershipStatus.EXPIRED,
                            m.updatedAt = :now
                        WHERE m.status = com.gymmanagement.enums.membership.MembershipStatus.ACTIVE
                          AND m.endDate IS NOT NULL
                          AND m.endDate < :today
                        """)
        int expireOverdueMemberships(@Param("today") LocalDate today, @Param("now") LocalDateTime now);
}
