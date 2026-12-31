package com.gymmanagement.repository.payment;

import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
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

    Optional<Payment> findFirstByMemberIdOrderByCreatedAtDescIdDesc(Long memberId);

    boolean existsByBankAccountNoAndBankReferenceCodeAndIdNot(String account, String reference, Long id);

    boolean existsByPaymentCode(String paymentCode);

    // A successful status alone can also come from demo data or an old manual entry.
    String VERIFIED_TRANSFER = """
            p.method='MB_BANK' AND p.provider='SEPAY'
            AND p.paid_at IS NOT NULL AND p.received_amount=p.amount AND p.amount>0
            AND EXISTS (SELECT 1 FROM payment_webhook_logs l
                WHERE l.payment_id=p.id AND l.provider=p.provider AND l.authenticated=1
                  AND l.result='PROCESSED' AND l.provider_transaction_id=p.provider_transaction_id)
            """;

    String VERIFIED_RECEIPT = "p.status='SUCCESS' AND " + VERIFIED_TRANSFER;

    @Query(value = """
            SELECT CAST(CASE WHEN EXISTS (
                SELECT 1 FROM payments p JOIN memberships m ON m.id=p.membership_id
                WHERE m.id=:membershipId AND p.member_id=m.member_id AND p.package_id=m.package_id
                  AND p.amount=ROUND(m.price_at_purchase,0) AND
            """ + VERIFIED_RECEIPT + ") THEN 1 ELSE 0 END AS bit)", nativeQuery = true)
    boolean hasConfirmedPayment(@Param("membershipId") Long membershipId);

    boolean existsByMembershipIdAndStatusIn(Long membershipId, Collection<PaymentStatus> statuses);

    @Query("""
            SELECT COUNT(p) FROM Payment p WHERE p.membership.id = :membershipId
            AND p.status <> com.gymmanagement.enums.payment.PaymentStatus.REFUNDED
            AND (p.status IN (com.gymmanagement.enums.payment.PaymentStatus.SUCCESS,
                 com.gymmanagement.enums.payment.PaymentStatus.REVIEW_REQUIRED,
                 com.gymmanagement.enums.payment.PaymentStatus.REFUND_PENDING)
                 OR p.paidAt IS NOT NULL OR p.receivedAmount > 0 OR p.providerTransactionId IS NOT NULL
                 OR EXISTS (SELECT l.id FROM PaymentWebhookLog l WHERE l.payment = p AND l.authenticated = true
                    AND l.result = com.gymmanagement.enums.payment.WebhookResult.REVIEW_REQUIRED))
            """)
    long countUnsettledReceipts(@Param("membershipId") Long membershipId);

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

    Optional<Payment> findByProviderTransactionId(String providerTransactionId);

    boolean existsByTransferContentAndStatus(String transferContent, PaymentStatus status);

    String SELECT_WITH_DETAILS = """
            SELECT p FROM Payment p
            JOIN FETCH p.member mb
            JOIN FETCH mb.user u
            JOIN FETCH p.membership ms
            LEFT JOIN FETCH p.gymPackage pkg
            """;

    @Query(SELECT_WITH_DETAILS + """
            WHERE p.id = :id
            """)
    Optional<Payment> findByIdWithDetails(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.paymentCode = :paymentCode")
    Optional<Payment> findByPaymentCodeForUpdate(@Param("paymentCode") String paymentCode);

    String SEARCH_FILTERS = """
            WHERE (:memberId IS NULL OR mb.id = :memberId)
              AND (:membershipId IS NULL OR ms.id = :membershipId)
              AND (:method IS NULL OR p.method = :method)
              AND (:status IS NULL OR p.status = :status)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), LOWER(p.paymentCode)) > 0
                   OR LOCATE(LOWER(:keyword), COLLATE(u.fullName AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(mb.memberCode)) > 0
                   OR (p.providerTransactionId IS NOT NULL AND LOCATE(LOWER(:keyword), LOWER(p.providerTransactionId)) > 0))
            """;

    @Query(value = SELECT_WITH_DETAILS + SEARCH_FILTERS,
            countQuery = """
                    SELECT COUNT(p) FROM Payment p
                    JOIN p.member mb
                    JOIN mb.user u
                    JOIN p.membership ms
                    """ + SEARCH_FILTERS)
    Page<Payment> searchPayments(
            @Param("keyword") String keyword,
            @Param("memberId") Long memberId,
            @Param("membershipId") Long membershipId,
            @Param("method") PaymentMethod method,
            @Param("status") PaymentStatus status,
            Pageable pageable
    );

    String EXPIRE_PAYMENT = """
            UPDATE Payment p
            SET p.status = com.gymmanagement.enums.payment.PaymentStatus.EXPIRED,
                p.failureReason = 'Giao dịch quá hạn thanh toán',
                p.updatedAt = :now
            """;

    @Modifying
    @Query(EXPIRE_PAYMENT + """
            WHERE p.status = com.gymmanagement.enums.payment.PaymentStatus.PENDING
              AND p.expiresAt IS NOT NULL
              AND p.expiresAt < :now
            """)
    int expireOverduePayments(@Param("now") LocalDateTime now);

    @Modifying
    @Query(EXPIRE_PAYMENT + """
            WHERE p.membership.id = :membershipId
              AND p.status = com.gymmanagement.enums.payment.PaymentStatus.PENDING
              AND p.expiresAt IS NOT NULL
              AND p.expiresAt <= :now
            """)
    int expireOverduePaymentsByMembershipId(@Param("membershipId") Long membershipId, @Param("now") LocalDateTime now);
}
