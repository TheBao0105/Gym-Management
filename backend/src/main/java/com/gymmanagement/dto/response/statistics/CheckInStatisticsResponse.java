package com.gymmanagement.dto.response.statistics;

import java.time.LocalDate;
import java.util.List;

public record CheckInStatisticsResponse(
        long totalSuccessfulCheckIns,
        long todaySuccessfulCheckIns,
        long currentlyCheckedIn,
        long deniedToday,
        List<DailyCheckInItem> dailyBreakdown
) {
    public record DailyCheckInItem(
            LocalDate date,
            long successfulCount,
            long deniedCount
    ) {
    }
}
