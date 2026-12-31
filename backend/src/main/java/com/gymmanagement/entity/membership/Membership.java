package com.gymmanagement.entity.membership;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.payment.PaymentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Formula;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "memberships")
@Getter
@Setter
@NoArgsConstructor
public class Membership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "package_id", nullable = false)
    private GymPackage gymPackage;

    @Column(name = "package_name", nullable = false, length = 150)
    private String packageName;

    @Column(name = "pt_only", nullable = false)
    private boolean ptOnly;

    @Enumerated(EnumType.STRING)
    @Column(name = "access_category", length = 20)
    private PackageCategory accessCategory;

    public boolean permits(Schedule slot) {
        if (slot.isPersonalTraining() ? ptSessionsIncluded <= 0 : ptOnly) return false;
        if (slot.isPersonalTraining() && slot.getTrainer() != null
                && !slot.getTrainer().acceptsPtPackage(gymPackage == null ? null : gymPackage.getId())) {
            return false;
        }
        if (accessCategory == null) return true; // Legacy contracts without a tier.
        return accessCategory.permits(slot.getRoom().getRoomType(), slot.isPersonalTraining(),
                slot.getTrainer() == null ? null : slot.getTrainer().getTrainerLevel());
    }

    @Column(name = "pt_sessions_included", nullable = false)
    private int ptSessionsIncluded;

    // Booked, completed and missed sessions consume one credit. Only timely or gym-initiated cancellations release it.
    @Formula("(select count(*) from bookings b where b.pt_membership_id = id and (b.status <> 'CANCELLED' or b.late_pt_cancellation = 1))")
    private int ptSessionsUsed;

    public int getPtSessionsRemaining() {
        return status == MembershipStatus.ACTIVE ? Math.max(0, ptSessionsIncluded - ptSessionsUsed) : 0;
    }

    @Column(name = "duration_months", nullable = false)
    private Integer durationMonths;

    @Column(name = "duration_days", nullable = false)
    private Integer durationDays;

    @Column(name = "price_at_purchase", nullable = false, precision = 15, scale = 2)
    private BigDecimal priceAtPurchase;

    // priceAtPurchase is the net payable amount matched against the verified receipt.
    @Column(name = "upgrade_credit")
    private Long upgradeCredit;

    public long paymentAmountVnd() {
        BigDecimal price = priceAtPurchase != null || gymPackage == null ? priceAtPurchase : gymPackage.getPrice();
        return price == null ? 0L : price.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MembershipStatus status = MembershipStatus.PENDING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "renewed_from_id")
    private Membership renewedFrom;

    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    @Enumerated(EnumType.STRING)
    @Formula("(select max(p.status) from payments p where p.membership_id = id and p.review_refund = 0"
            + " and p.status in ('REFUND_PENDING','REFUNDED'))")
    private PaymentStatus refundStatus;

    @Column(name = "cancellation_requested_at")
    private LocalDateTime cancellationRequestedAt;

    @Column(name = "cancellation_request_reason", length = 500)
    private String cancellationRequestReason;

    @Column(name = "frozen_until")
    private LocalDate frozenUntil;

    public boolean frozenOn(LocalDate day) {
        return frozenUntil != null && !day.isAfter(frozenUntil);
    }

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdBy;

    @Column(name = "confirmation_required", nullable = false)
    private boolean confirmationRequired;

    @Column(name = "member_confirmed_at")
    private LocalDateTime memberConfirmedAt;

    @Column(name = "order_expires_at")
    private LocalDateTime orderExpiresAt;

    public boolean orderExpiredAt(LocalDateTime time) {
        return orderExpiresAt != null && !time.isBefore(orderExpiresAt);
    }

    public boolean awaitingConfirmation() {
        return status == MembershipStatus.PENDING && confirmationRequired;
    }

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
            this.status = MembershipStatus.PENDING;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public boolean isValidOn(LocalDate date) {
        return status == MembershipStatus.ACTIVE
                && startDate != null
                && endDate != null
                && !date.isBefore(startDate)
                && !date.isAfter(endDate) && !frozenOn(date);
    }
}
