package com.gymmanagement.dto.response.training;

import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.training.CheckIn;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

public record CheckInResponse(
        Long id,
        Long memberId,
        String memberCode,
        String memberName,
        Long membershipId,
        String packageName,
        Long bookingId,
        boolean openPtBooking,
        LocalDateTime checkInTime,
        LocalDateTime checkOutTime,
        LocalDateTime workoutConfirmedAt,
        String method,
        String status,
        boolean allowed,
        String denialReason,
        LocalDateTime createdAt,
        String avatarUrl,
        LocalDate membershipEndDate,
        Long daysRemaining,
        List<PtSession> pendingPtSessions
) {
    public record PtSession(Long visitId, Long bookingId, String title, LocalDateTime startTime,
                            LocalDateTime endTime, BookingStatus report) {}
    public record Session(Long id, String title, LocalDateTime startTime, LocalDateTime endTime) {}
    public record ManualPreview(Long memberId, String memberCode, String memberName, String avatarUrl) {}

    public static CheckInResponse from(CheckIn checkIn) {
        return from(checkIn, List.of());
    }

    public static CheckInResponse from(CheckIn checkIn, List<PtSession> pendingPtSessions) {
        Member member = checkIn.getMember();
        Membership membership = checkIn.getMembership();
        LocalDate endDate = membership == null ? null : membership.getEndDate();
        LocalDate arrival = checkIn.getCheckInTime().toLocalDate();
        return new CheckInResponse(
                checkIn.getId(),
                member.getId(),
                member.getMemberCode(),
                member.getUser().getFullName(),
                membership != null ? membership.getId() : null,
                membership != null ? membership.getPackageName() : null,
                checkIn.getBooking() != null ? checkIn.getBooking().getId() : null,
                checkIn.getStatus() == CheckInStatus.CHECKED_IN && checkIn.getBooking() != null
                        && checkIn.getBooking().getPtMembership() != null,
                checkIn.getCheckInTime(),
                checkIn.getCheckOutTime(),
                checkIn.getWorkoutConfirmedAt(),
                checkIn.getMethod().name(),
                checkIn.getStatus().name(),
                checkIn.getStatus() != CheckInStatus.DENIED,
                checkIn.getDenialReason(),
                checkIn.getCreatedAt(),
                member.getUser().getAvatarUrl(),
                endDate,
                endDate == null ? null : Math.max(0, ChronoUnit.DAYS.between(arrival, endDate)),
                pendingPtSessions
        );
    }
}
