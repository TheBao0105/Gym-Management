package com.gymmanagement.entity.training;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.ScheduleStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

@Entity
@Table(name = "bookings")
@Getter
@Setter
@NoArgsConstructor
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private long rowVersion;

    @Column(name = "booking_code", nullable = false, unique = true, length = 30)
    private String bookingCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private Schedule schedule;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pt_membership_id")
    private Membership ptMembership;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_membership_id")
    private Membership groupMembership;

    public Membership getBookedMembership() {
        return ptMembership != null ? ptMembership : groupMembership;
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "pt_report", length = 12)
    private BookingStatus ptReport;
    private LocalDateTime ptReportedAt;
    private LocalDateTime ptConfirmedAt;
    private Long ptConfirmedBy;
    private Long workoutVisitId;
    @Column(length = 500)
    private String ptOverrideReason;
    @Column(name = "pt_session_rate", updatable = false)
    private Long ptSessionRate;
    @Column(name = "pt_trainer_id", updatable = false)
    private Long ptTrainerId;

    private Long ptBase;
    private Integer ptRate;
    private Integer ptNoShowRate;
    @Column(precision = 15, scale = 2)
    private BigDecimal ptHourlyRate;
    private Integer ptAttendanceRate;
    private Long ptCommission;
    private Long payoutId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookingStatus status = BookingStatus.BOOKED;

    @Column(length = 500)
    private String notes;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public boolean missingPtTerms() {
        return status == BookingStatus.BOOKED && ptMembership != null && ptSessionRate == null
                && (ptCommission == null || ptRate == null || ptNoShowRate == null);
    }

    @Column(name = "late_pt_cancellation", nullable = false)
    private boolean latePtCancellation;

    public static final int MEMBER_CANCEL_MIN_HOURS_BEFORE = 2;

    public boolean workoutConfirmed() {
        return workoutVisitId != null && (!schedule.isPersonalTraining() || ptConfirmedAt != null);
    }

    public boolean memberCanCancel(LocalDateTime now) {
        return status == BookingStatus.BOOKED && ptReport == null
                && schedule.getStartTime().isAfter(now)
                && (ptMembership != null || schedule.getStartTime().isAfter(now.plusHours(MEMBER_CANCEL_MIN_HOURS_BEFORE)));
    }

    public boolean costsPtSession(LocalDateTime now) {
        return ptMembership != null && memberCanCancel(now)
                && !schedule.getStartTime().isAfter(now.plusHours(MEMBER_CANCEL_MIN_HOURS_BEFORE));
    }

    public Long earnedSessionPay() {
        if (ptSessionRate == null || ptConfirmedAt == null || ptConfirmedBy == null
                || !schedule.isPersonalTraining() || schedule.getStatus() == ScheduleStatus.CANCELLED
                || ptTrainerId == null || schedule.getTrainer() == null || !ptTrainerId.equals(schedule.getTrainer().getId())) {
            return null;
        }
        if (status == BookingStatus.COMPLETED) return ptSessionRate;
        // A missing snapshot keeps the original no-show terms on older bookings.
        if (status != BookingStatus.NO_SHOW || ptNoShowRate == null) return null;
        return BigDecimal.valueOf(ptSessionRate).multiply(BigDecimal.valueOf(ptNoShowRate, 2))
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    public void cancel(LocalDateTime now, String reason) {
        status = BookingStatus.CANCELLED;
        cancelledAt = now;
        cancelReason = reason;
        // Keep the payout link so a previous transfer can still be reconciled.
        ptCommission = null;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        updatedAt = createdAt;
        if (this.status == null) {
            this.status = BookingStatus.BOOKED;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
