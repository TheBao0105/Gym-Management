package com.gymmanagement.entity.payment;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Formula;

import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_code", nullable = false, unique = true, length = 40)
    private String paymentCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id", nullable = false)
    private Membership membership;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "package_id")
    private GymPackage gymPackage;

    @Column(nullable = false)
    private Long amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(name = "transfer_content", length = 255)
    private String transferContent;

    @Column(name = "bank_code", length = 30)
    private String bankCode;

    @Column(name = "bank_account_no", length = 30)
    private String bankAccountNo;

    @Column(name = "bank_account_name", length = 150)
    private String bankAccountName;

    @Column(name = "qr_code_url", length = 1000)
    private String qrCodeUrl;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(length = 30)
    private String provider;

    @Column(name = "provider_transaction_id", length = 100)
    private String providerTransactionId;

    @Column(name = "bank_reference_code", length = 100)
    private String bankReferenceCode;

    @Column(name = "received_amount")
    private Long receivedAmount;

    @Column(name = "review_refund", nullable = false)
    private boolean reviewRefund;

    @Formula("(select count(*) from payment_webhook_logs wl where wl.payment_id = id and wl.authenticated = 1 and wl.result = 'REVIEW_REQUIRED')")
    private int reviewLogCount;

    // Preserve the original amounts and evidence on historical receipts.
    @Column(name = "adjustment_amount", insertable = false, updatable = false)
    private Long adjustmentAmount;
    @Column(name = "adjustment_note", insertable = false, updatable = false)
    private String adjustmentNote;
    @Column(name = "adjusted_at", insertable = false, updatable = false)
    private LocalDateTime adjustedAt;
    @Column(name = "adjusted_by", insertable = false, updatable = false)
    private Long adjustedBy;

    public boolean needsReview() {
        return status == PaymentStatus.REVIEW_REQUIRED || status == PaymentStatus.REFUND_PENDING
                || reviewLogCount > 0;
    }

    @Column(name = "simulated_refund", nullable = false)
    private boolean simulatedRefund;

    @Column(name = "refund_amount")
    private Long refundAmount;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    @Column(name = "refund_reason", length = 500)
    private String refundReason;

    @Column(name = "refund_request_id", length = 36)
    private String refundRequestId;

    @Column(name = "refund_cancel_membership")
    private Boolean refundCancelMembership;

    @Column(name = "refund_reference", length = 100)
    private String refundReference;

    @Column(name = "refund_confirmed_by")
    private Long refundConfirmedBy;

    @Column(name = "refund_bank_bin", length = 6)
    private String refundBankBin;

    @Column(name = "refund_account_no", length = 19)
    private String refundAccountNo;

    @Column(name = "refund_transfer_code", length = 20)
    private String refundTransferCode;

    @Column(name = "refund_requested_at")
    private LocalDateTime refundRequestedAt;

    @Column(name = "refund_requested_by")
    private Long refundRequestedBy;

    @Column(name = "refund_transaction_id", length = 100)
    private String refundTransactionId;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_by_user_id")
    private User confirmedBy;

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.status == null) {
            this.status = PaymentStatus.PENDING;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
