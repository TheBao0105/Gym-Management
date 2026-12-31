package com.gymmanagement.dto.response.statistics;

public record MemberStatisticsResponse(
        long totalMembers,
        long activeMembers,
        long inactiveMembers,
        long suspendedMembers,
        long activeMemberships,
        long expiredMemberships,
        long pendingMemberships,
        long awaitingConfirmation,
        long expiredOrders,
        long newMembersThisMonth
) {
}
