package com.gymmanagement.controller.statistics;

import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.statistics.CheckInStatisticsResponse;
import com.gymmanagement.dto.response.statistics.DashboardStatisticsResponse;
import com.gymmanagement.dto.response.statistics.MemberStatisticsResponse;
import com.gymmanagement.dto.response.statistics.RevenueStatisticsResponse;
import com.gymmanagement.service.statistics.StatisticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/statistics")
@RequiredArgsConstructor
@Tag(name = "Statistics", description = "Thống kê & Dashboard theo vai trò")
public class StatisticsController {

    private final StatisticsService statisticsService;

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Số liệu Dashboard tương ứng vai trò đang đăng nhập")
    public ResponseEntity<ApiResponse<DashboardStatisticsResponse>> getDashboard() {
        return ResponseEntity.ok(ApiResponse.ok(statisticsService.getDashboard()));
    }

    @GetMapping("/operations")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<StatisticsService.Operations> operations(@RequestParam(defaultValue="6") int months) {
        return ApiResponse.ok(statisticsService.operations(months));
    }

    @GetMapping("/revenue")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Thống kê doanh thu theo tháng (ADMIN)")
    public ResponseEntity<ApiResponse<RevenueStatisticsResponse>> getRevenue(
            @RequestParam(defaultValue = "6") int months
    ) {
        return ResponseEntity.ok(ApiResponse.ok(statisticsService.getRevenueStatistics(months)));
    }

    @GetMapping("/members")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Thống kê hội viên & gói tập (ADMIN / EMPLOYEE)")
    public ResponseEntity<ApiResponse<MemberStatisticsResponse>> getMembers() {
        return ResponseEntity.ok(ApiResponse.ok(statisticsService.getMemberStatistics()));
    }

    @GetMapping("/checkins")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Thống kê lượt Check-in theo ngày (ADMIN / EMPLOYEE)")
    public ResponseEntity<ApiResponse<CheckInStatisticsResponse>> getCheckIns(
            @RequestParam(defaultValue = "7") int days
    ) {
        return ResponseEntity.ok(ApiResponse.ok(statisticsService.getCheckInStatistics(days)));
    }
}
