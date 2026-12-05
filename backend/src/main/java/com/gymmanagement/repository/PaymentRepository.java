package com.gymmanagement.repository;

import com.gymmanagement.entity.Payment;
import com.gymmanagement.enums.PaymentMethod;
import com.gymmanagement.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    boolean existsByPaymentCode(String paymentCode);

    boolean existsByMembershipIdAndStatusIn(Long membershipId, Collection<PaymentStatus> statuses);

    List<Payment> findByMembershipIdAndStatus(Long membershipId, PaymentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM Payment p
            WHERE p.membership.id = :membershipId
              AND p.status = :status
            ORDER BY p.id ASC
            """)
    List<Payment> findByMembershipIdAndStatusForUpdate(
            @Param("membershipId") Long membershipId,
            @Param("status") PaymentStatus status
    );

    @Query("SELECT p.membership.id FROM Payment p WHERE p.paymentCode = :paymentCode")
    Optional<Long> findMembershipIdByPaymentCode(@Param("paymentCode") String paymentCode);

    @Query("SELECT p.membership.id FROM Payment p WHERE p.id = :id")
    Optional<Long> findMembershipIdById(@Param("id") Long id);

    Optional<Payment> findByPaymentCode(String paymentCode);

    Optional<Payment> findByProviderTransactionId(String providerTransactionId);

    Optional<Payment> findByProviderAndProviderTransactionId(String provider, String providerTransactionId);

    boolean existsByTransferContentAndStatus(String transferContent, PaymentStatus status);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.member mb
            JOIN FETCH mb.user u
            JOIN FETCH p.membership ms
            LEFT JOIN FETCH p.gymPackage pkg
            WHERE p.id = :id
            """)
    Optional<Payment> findByIdWithDetails(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.paymentCode = :paymentCode")
    Optional<Payment> findByPaymentCodeForUpdate(@Param("paymentCode") String paymentCode);

    @Query(
            value = """
                    SELECT p FROM Payment p
                    JOIN FETCH p.member mb
                    JOIN FETCH mb.user u
                    JOIN FETCH p.membership ms
                    LEFT JOIN FETCH p.gymPackage pkg
                    WHERE (:memberId IS NULL OR mb.id = :memberId)
                      AND (:membershipId IS NULL OR ms.id = :membershipId)
                      AND (:method IS NULL OR p.method = :method)
                      AND (:status IS NULL OR p.status = :status)
                      AND (:keyword IS NULL
                           OR LOWER(p.paymentCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (p.providerTransactionId IS NOT NULL AND LOWER(p.providerTransactionId) LIKE LOWER(CONCAT('%', :keyword, '%'))))
                    """,
            countQuery = """
                    SELECT COUNT(p) FROM Payment p
                    JOIN p.member mb
                    JOIN mb.user u
                    JOIN p.membership ms
                    WHERE (:memberId IS NULL OR mb.id = :memberId)
                      AND (:membershipId IS NULL OR ms.id = :membershipId)
                      AND (:method IS NULL OR p.method = :method)
                      AND (:status IS NULL OR p.status = :status)
                      AND (:keyword IS NULL
                           OR LOWER(p.paymentCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(mb.memberCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (p.providerTransactionId IS NOT NULL AND LOWER(p.providerTransactionId) LIKE LOWER(CONCAT('%', :keyword, '%'))))
                    """
    )
    Page<Payment> searchPayments(
            @Param("keyword") String keyword,
            @Param("memberId") Long memberId,
            @Param("membershipId") Long membershipId,
            @Param("method") PaymentMethod method,
            @Param("status") PaymentStatus status,
            Pageable pageable
    );

    @Modifying
    @Query("""
            UPDATE Payment p
            SET p.status = com.gymmanagement.enums.PaymentStatus.EXPIRED,
                p.failureReason = 'Giao dịch quá hạn thanh toán',
                p.updatedAt = :now
            WHERE p.status = com.gymmanagement.enums.PaymentStatus.PENDING
              AND p.expiresAt IS NOT NULL
              AND p.expiresAt < :now
            """)
    int expireOverduePayments(@Param("now") LocalDateTime now);

    @Modifying
    @Query("""
            UPDATE Payment p
            SET p.status = com.gymmanagement.enums.PaymentStatus.EXPIRED,
                p.failureReason = 'Giao dịch quá hạn thanh toán',
                p.updatedAt = :now
            WHERE p.membership.id = :membershipId
              AND p.status = com.gymmanagement.enums.PaymentStatus.PENDING
              AND p.expiresAt IS NOT NULL
              AND p.expiresAt <= :now
            """)
    int expireOverduePaymentsByMembershipId(@Param("membershipId") Long membershipId, @Param("now") LocalDateTime now);
}
