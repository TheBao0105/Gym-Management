package com.gymmanagement.dto.response.training;

import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInStatus;

import java.time.LocalDateTime;

public record BookingResponse(
        Long id,
        String bookingCode,
        Long memberId,
        String memberCode,
        String memberName,
        Long scheduleId,
        String scheduleTitle,
        String roomName,
        Long trainerId,
        String trainerName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        BookingStatus status,
        Long membershipId,
        Long packageId,
        String packageName,
        boolean hasCheckIn,
        boolean hasCheckOut,
        boolean workoutConfirmed,
        boolean personalTraining,
        BookingStatus ptReport,
        boolean awaitingMemberConfirmation,
        boolean missingPtTerms,
        boolean memberCanCancel,
        boolean latePtCancellation,
        String notes,
        LocalDateTime cancelledAt,
        String cancelReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static BookingResponse from(Booking b, LocalDateTime now, CheckInStatus attendance) {
        Member m = b.getMember();
        Schedule s = b.getSchedule();
        var pass = b.getBookedMembership();
        return new BookingResponse(
                b.getId(),
                b.getBookingCode(),
                m.getId(),
                m.getMemberCode(),
                m.getUser().getFullName(),
                s.getId(),
                s.getTitle(),
                s.getRoom().getName(),
                s.getTrainer() != null ? s.getTrainer().getId() : null,
                s.getTrainer() != null ? s.getTrainer().getFullName() : null,
                s.getStartTime(),
                s.getEndTime(),
                b.getStatus(),
                pass == null ? null : pass.getId(),
                pass == null || pass.getGymPackage() == null ? null : pass.getGymPackage().getId(),
                pass == null ? null : pass.getPackageName(),
                attendance != null,
                attendance == CheckInStatus.CHECKED_OUT,
                b.workoutConfirmed(),
                s.isPersonalTraining(),
                b.getPtReport(),
                false, // Kept for clients that still read awaitingMemberConfirmation.
                b.missingPtTerms(),
                b.memberCanCancel(now),
                b.isLatePtCancellation() || b.costsPtSession(now),
                b.getNotes(),
                b.getCancelledAt(),
                b.getCancelReason(),
                b.getCreatedAt(),
                b.getUpdatedAt()
        );
    }
}
