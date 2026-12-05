package com.gymmanagement.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record RevenueStatisticsResponse(
        BigDecimal totalRevenue,
        BigDecimal currentMonthRevenue,
        BigDecimal previousMonthRevenue,
        long totalSuccessfulTransactions,
        List<MonthlyRevenueItem> monthlyBreakdown
) {
    public record MonthlyRevenueItem(
            int year,
            int month,
            BigDecimal revenue,
            long transactionCount
    ) {
    }
}
