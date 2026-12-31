package com.gymmanagement.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.gymmanagement.enums.Role;

import java.math.BigDecimal;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DashboardStatisticsResponse(
        Role role,
        AdminDashboard admin,
        EmployeeDashboard employee,
        MemberDashboard member,
        List<MonthlyGrowth> membershipGrowth,
        List<TrainerRank> topTrainers
) {
    public record MonthlyGrowth(String month, long count) {}

    public record TrainerRank(
            long id, String fullName, String specialties, int experienceYears,
            long classCount, long bookedTotal, long capacity
    ) {}

    public record AdminDashboard(
            long totalMembers,
            long activeMembers,
            long activeMemberships,
            long expiredMemberships,
            BigDecimal totalRevenue,
            BigDecimal monthlyRevenue,
            BigDecimal monthlyReceived,
            long totalCheckIns,
            long todayCheckIns,
            long totalSchedules,
            long upcomingSchedules,
            double roomUtilizationRate
    ) {
    }

    public record EmployeeDashboard(
            long totalMembers,
            long activeMembers,
            long todaySchedulesCount,
            long upcomingSchedulesCount,
            long todayCheckInsCount,
            long currentlyCheckedInCount,
            List<ScheduleResponse> todaySchedules,
            List<CheckInResponse> recentCheckIns
    ) {
    }

    public record MemberDashboard(
            String memberCode,
            String memberStatus,
            MembershipResponse activeMembership,
            MembershipResponse pendingMembership,
            boolean paymentNeedsReview,
            boolean hasExpiredPass,
            long upcomingBookingsCount,
            long totalBookingsCount,
            BigDecimal totalPaidAmount,
            List<BookingResponse> upcomingBookings,
            List<PaymentResponse> recentPayments
    ) {
    }
}
