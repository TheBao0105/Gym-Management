package com.gymmanagement.dto.response;

import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.enums.MembershipStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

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
        Long renewedFromId,
        LocalDateTime activatedAt,
        LocalDateTime cancelledAt,
        String cancelReason,
        String notes,
        boolean validForUse,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    private static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public static MembershipResponse from(Membership m) {
        return from(m, LocalDate.now(DEFAULT_APP_ZONE));
    }

    public static MembershipResponse from(Membership m, Clock clock) {
        LocalDate today = clock != null ? LocalDate.now(clock) : LocalDate.now(DEFAULT_APP_ZONE);
        return from(m, today);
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
                m.getRenewedFrom() != null ? m.getRenewedFrom().getId() : null,
                m.getActivatedAt(),
                m.getCancelledAt(),
                m.getCancelReason(),
                m.getNotes(),
                m.isValidOn(effectiveDate),
                m.getCreatedAt(),
                m.getUpdatedAt()
        );
    }
}
