package com.gymmanagement.dto.response;

import com.gymmanagement.entity.Booking;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Schedule;
import com.gymmanagement.enums.BookingStatus;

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
        String trainerName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        BookingStatus status,
        String notes,
        LocalDateTime cancelledAt,
        String cancelReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static BookingResponse from(Booking b) {
        Member m = b.getMember();
        Schedule s = b.getSchedule();
        return new BookingResponse(
                b.getId(),
                b.getBookingCode(),
                m.getId(),
                m.getMemberCode(),
                m.getUser().getFullName(),
                s.getId(),
                s.getTitle(),
                s.getRoom().getName(),
                s.getTrainer() != null ? s.getTrainer().getFullName() : null,
                s.getStartTime(),
                s.getEndTime(),
                b.getStatus(),
                b.getNotes(),
                b.getCancelledAt(),
                b.getCancelReason(),
                b.getCreatedAt(),
                b.getUpdatedAt()
        );
    }
}
