package com.gymmanagement.dto.response.staff;

import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.ScheduleStatus;

import java.time.LocalDateTime;
import java.util.List;

public record TrainerPayrollResponse(Long trainerId, String name, Long userId, Long sessionRate,
        long completed, long absent, long totalPay, List<Lesson> lessons,
        boolean allPackages, List<PtPackage> packages) {
    public record PtPackage(Long id, String code, String name, int sessions, int durationDays, boolean assigned) {}

    public record Lesson(Long id, String title, String roomName, LocalDateTime startTime, LocalDateTime endTime,
            ScheduleStatus status, boolean personalTraining, int capacity, List<Attendee> attendees) {}

    public record Attendee(Long bookingId, String memberName, String memberCode, BookingStatus status,
            BookingStatus report, LocalDateTime reportedAt, boolean awaitingMemberConfirmation,
            LocalDateTime confirmedAt, String overrideReason,
            Long sessionPay, Integer noShowPercent, boolean missingPtTerms, Long legacyCommission, Long payoutId, Long packageId, String packageName,
            boolean hasCheckIn, boolean hasCheckOut, boolean workoutConfirmed) {}
}
