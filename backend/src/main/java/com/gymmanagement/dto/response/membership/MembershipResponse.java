package com.gymmanagement.dto.response.membership;

import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.payment.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;

public record MembershipResponse(
        Long id,
        Long memberId,
        String memberCode,
        String memberName,
        String memberEmail,
        Long packageId,
        String packageCode,
        String packageName,
        Integer durationDays,
        Integer durationMonths,
        BigDecimal priceAtPurchase,
        LocalDate startDate,
        LocalDate endDate,
        MembershipStatus status,
        boolean ptOnly,
        boolean groupClasses,
        PackageCategory accessCategory,
        int ptSessionsIncluded,
        int ptSessionsRemaining,
        Long renewedFromId,
        Long upgradeCredit,
        String cancellationRequestReason,
        LocalDate frozenUntil,
        PaymentStatus refundStatus,
        LocalDateTime cancellationRequestedAt,
        LocalDateTime activatedAt,
        LocalDateTime cancelledAt,
        String cancelReason,
        String notes,
        boolean validForUse,
        String createdByName,
        String createdByRole,
        boolean awaitingConfirmation,
        LocalDateTime memberConfirmedAt,
        LocalDateTime orderExpiresAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static MembershipResponse from(Membership m) {
        return from(m, LocalDate.now(DEFAULT_APP_ZONE));
    }

    public static MembershipResponse from(Membership m, LocalDate referenceDate) {
        LocalDate effectiveDate = referenceDate != null ? referenceDate : LocalDate.now(DEFAULT_APP_ZONE);
        Member member = m.getMember();
        GymPackage pkg = m.getGymPackage();
        return new MembershipResponse(
                m.getId(),
                member.getId(),
                member.getMemberCode(),
                member.getUser().getFullName(),
                member.getUser().getEmail(),
                pkg.getId(),
                pkg.getCode(),
                m.getPackageName(),
                m.getDurationDays(),
                m.getDurationMonths(),
                m.getPriceAtPurchase(),
                m.getStartDate(),
                m.getEndDate(),
                m.getStatus(),
                m.isPtOnly(),
                !m.isPtOnly() && (m.getAccessCategory() == null || m.getAccessCategory().allowsGroups()),
                m.getAccessCategory(),
                m.getPtSessionsIncluded(),
                m.getPtSessionsRemaining(),
                m.getRenewedFrom() != null ? m.getRenewedFrom().getId() : null,
                m.getUpgradeCredit(),
                m.getCancellationRequestReason(),
                m.getFrozenUntil(),
                m.getRefundStatus(),
                m.getCancellationRequestedAt(),
                m.getActivatedAt(),
                m.getCancelledAt(),
                m.getCancelReason(),
                m.getNotes(),
                m.isValidOn(effectiveDate),
                m.getCreatedBy() != null ? m.getCreatedBy().getFullName() : null,
                m.getCreatedBy() != null && m.getCreatedBy().getRole() != null ? m.getCreatedBy().getRole().name() : null,
                m.awaitingConfirmation(),
                m.getMemberConfirmedAt(),
                m.getOrderExpiresAt(),
                m.getCreatedAt(),
                m.getUpdatedAt()
        );
    }
}
