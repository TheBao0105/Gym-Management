package com.gymmanagement.dto.response;

import com.gymmanagement.entity.CheckIn;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.enums.CheckInStatus;

import java.time.LocalDateTime;

public record CheckInResponse(
        Long id,
        Long memberId,
        String memberCode,
        String memberName,
        Long membershipId,
        String packageName,
        Long bookingId,
        LocalDateTime checkInTime,
        LocalDateTime checkOutTime,
        String method,
        String status,
        boolean allowed,
        String denialReason,
        LocalDateTime createdAt
) {
    public static CheckInResponse from(CheckIn checkIn) {
        Member member = checkIn.getMember();
        Membership membership = checkIn.getMembership();
        return new CheckInResponse(
                checkIn.getId(),
                member.getId(),
                member.getMemberCode(),
                member.getUser().getFullName(),
                membership != null ? membership.getId() : null,
                membership != null ? membership.getPackageName() : null,
                checkIn.getBooking() != null ? checkIn.getBooking().getId() : null,
                checkIn.getCheckInTime(),
                checkIn.getCheckOutTime(),
                checkIn.getMethod().name(),
                checkIn.getStatus().name(),
                checkIn.getStatus() != CheckInStatus.DENIED,
                checkIn.getDenialReason(),
                checkIn.getCreatedAt()
        );
    }
}
