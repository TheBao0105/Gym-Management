package com.gymmanagement.dto.response.statistics;

import java.math.BigDecimal;
import java.util.List;

public record RevenueStatisticsResponse(
        BigDecimal totalRevenue,
        BigDecimal currentMonthRevenue,
        BigDecimal previousMonthRevenue,
        BigDecimal totalReceived,
        BigDecimal currentMonthReceived,
        long totalSuccessfulTransactions,
        List<MonthlyRevenueItem> monthlyBreakdown
) {
    public record MonthlyRevenueItem(
            int year,
            int month,
            BigDecimal revenue,
            BigDecimal received,
            long transactionCount
    ) {
    }
}
