package com.gymmanagement.service;

import com.gymmanagement.dto.response.*;
import com.gymmanagement.dto.response.CheckInStatisticsResponse.DailyCheckInItem;
import com.gymmanagement.dto.response.DashboardStatisticsResponse.AdminDashboard;
import com.gymmanagement.dto.response.DashboardStatisticsResponse.EmployeeDashboard;
import com.gymmanagement.dto.response.DashboardStatisticsResponse.MemberDashboard;
import com.gymmanagement.dto.response.DashboardStatisticsResponse.MonthlyGrowth;
import com.gymmanagement.dto.response.DashboardStatisticsResponse.TrainerRank;
import com.gymmanagement.dto.response.RevenueStatisticsResponse.MonthlyRevenueItem;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.enums.BookingStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.ScheduleStatus;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.*;
import com.gymmanagement.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StatisticsService {

    private static final String NET_REVENUE_EXPR = """
            CASE
                WHEN status = 'SUCCESS' THEN amount
                WHEN status = 'REFUNDED' THEN amount - COALESCE(refund_amount, 0)
                ELSE 0
            END
            """;

    private final JdbcTemplate jdbcTemplate;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final ScheduleRepository scheduleRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final CheckInRepository checkInRepository;

    @Transactional(readOnly = true)
    public DashboardStatisticsResponse getDashboard() {
        Role role = SecurityUtils.getCurrentUserRole();
        LocalDate today = LocalDate.now(CheckInService.DEFAULT_APP_ZONE);
        return switch (role) {
            case ADMIN -> new DashboardStatisticsResponse(role, buildAdminDashboard(), null, null,
                    membershipGrowth(today), topTrainers(today));
            case EMPLOYEE -> new DashboardStatisticsResponse(role, null, buildEmployeeDashboard(), null,
                    membershipGrowth(today), topTrainers(today));
            case MEMBER -> new DashboardStatisticsResponse(role, null, null, buildMemberDashboard(), null, null);
        };
    }

    @Transactional(readOnly = true)
    public RevenueStatisticsResponse getRevenueStatistics(int months) {
        int safeMonths = Math.min(Math.max(months, 1), 24);
        LocalDate now = LocalDate.now();
        LocalDate currentMonthStart = now.withDayOfMonth(1);
        LocalDate previousMonthStart = currentMonthStart.minusMonths(1);
        LocalDate fromDate = currentMonthStart.minusMonths(safeMonths - 1L);

        BigDecimal totalRevenue = querySum(
                "SELECT COALESCE(SUM(" + NET_REVENUE_EXPR + "), 0) FROM payments WHERE status IN ('SUCCESS', 'REFUNDED')");
        BigDecimal currentMonthRevenue = querySum(
                "SELECT COALESCE(SUM(" + NET_REVENUE_EXPR + "), 0) FROM payments WHERE status IN ('SUCCESS', 'REFUNDED') AND paid_at >= ?",
                currentMonthStart.atStartOfDay());
        BigDecimal previousMonthRevenue = querySum(
                "SELECT COALESCE(SUM(" + NET_REVENUE_EXPR + "), 0) FROM payments WHERE status IN ('SUCCESS', 'REFUNDED') AND paid_at >= ? AND paid_at < ?",
                previousMonthStart.atStartOfDay(), currentMonthStart.atStartOfDay());
        long totalTx = queryCount(
                "SELECT COUNT(*) FROM payments WHERE status = 'SUCCESS' OR (status = 'REFUNDED' AND amount > COALESCE(refund_amount, 0))");

        List<MonthlyRevenueItem> breakdown = jdbcTemplate.query(
                """
                SELECT YEAR(paid_at) AS yr, MONTH(paid_at) AS mo,
                       COALESCE(SUM(
                           CASE
                               WHEN status = 'SUCCESS' THEN amount
                               WHEN status = 'REFUNDED' THEN amount - COALESCE(refund_amount, 0)
                               ELSE 0
                           END
                       ), 0) AS rev,
                       SUM(
                           CASE
                               WHEN status = 'SUCCESS' OR (status = 'REFUNDED' AND amount > COALESCE(refund_amount, 0)) THEN 1
                               ELSE 0
                           END
                       ) AS cnt
                FROM payments
                WHERE status IN ('SUCCESS', 'REFUNDED') AND paid_at >= ?
                GROUP BY YEAR(paid_at), MONTH(paid_at)
                ORDER BY yr ASC, mo ASC
                """,
                (rs, rowNum) -> new MonthlyRevenueItem(
                        rs.getInt("yr"),
                        rs.getInt("mo"),
                        rs.getBigDecimal("rev"),
                        rs.getLong("cnt")
                ),
                fromDate.atStartOfDay()
        );

        return new RevenueStatisticsResponse(
                totalRevenue,
                currentMonthRevenue,
                previousMonthRevenue,
                totalTx,
                breakdown
        );
    }

    @Transactional(readOnly = true)
    public MemberStatisticsResponse getMemberStatistics() {
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();

        long total = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0");
        long active = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0 AND status = 'ACTIVE'");
        long inactive = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0 AND status = 'INACTIVE'");
        long suspended = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0 AND status = 'SUSPENDED'");
        long activeMs = queryCount("SELECT COUNT(*) FROM memberships WHERE status = 'ACTIVE'");
        long expiredMs = queryCount("SELECT COUNT(*) FROM memberships WHERE status = 'EXPIRED'");
        long pendingMs = queryCount("SELECT COUNT(*) FROM memberships WHERE status = 'PENDING'");
        long newThisMonth = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0 AND created_at >= ?", monthStart);

        return new MemberStatisticsResponse(total, active, inactive, suspended, activeMs, expiredMs, pendingMs, newThisMonth);
    }

    @Transactional(readOnly = true)
    public CheckInStatisticsResponse getCheckInStatistics(int days) {
        int safeDays = Math.min(Math.max(days, 1), 60);
        LocalDate today = LocalDate.now();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime fromDate = today.minusDays(safeDays - 1L).atStartOfDay();

        long totalSuccess = queryCount(
                "SELECT COUNT(*) FROM check_ins WHERE status IN ('CHECKED_IN', 'CHECKED_OUT')");
        long todaySuccess = queryCount(
                "SELECT COUNT(*) FROM check_ins WHERE status IN ('CHECKED_IN', 'CHECKED_OUT') AND check_in_time >= ?",
                todayStart);
        long currentlyInside = queryCount(
                "SELECT COUNT(*) FROM check_ins WHERE status = 'CHECKED_IN' AND check_out_time IS NULL");
        long deniedToday = queryCount(
                "SELECT COUNT(*) FROM check_ins WHERE status = 'DENIED' AND check_in_time >= ?",
                todayStart);

        List<DailyCheckInItem> daily = jdbcTemplate.query(
                """
                SELECT CAST(check_in_time AS DATE) AS dt,
                       SUM(CASE WHEN status IN ('CHECKED_IN', 'CHECKED_OUT') THEN 1 ELSE 0 END) AS ok_cnt,
                       SUM(CASE WHEN status = 'DENIED' THEN 1 ELSE 0 END) AS denied_cnt
                FROM check_ins
                WHERE check_in_time >= ?
                GROUP BY CAST(check_in_time AS DATE)
                ORDER BY dt ASC
                """,
                (rs, rowNum) -> {
                    Date d = rs.getDate("dt");
                    return new DailyCheckInItem(
                            d != null ? d.toLocalDate() : today,
                            rs.getLong("ok_cnt"),
                            rs.getLong("denied_cnt")
                    );
                },
                fromDate
        );

        return new CheckInStatisticsResponse(totalSuccess, todaySuccess, currentlyInside, deniedToday, daily);
    }

    private List<MonthlyGrowth> membershipGrowth(LocalDate today) {
        LocalDate month = today.withDayOfMonth(1);
        return jdbcTemplate.query("""
                SELECT CONVERT(char(7), activity_date, 126) AS period, COUNT_BIG(*) AS registrations
                FROM memberships
                CROSS APPLY (VALUES (COALESCE(activated_at, start_date, created_at))) d(activity_date)
                WHERE status <> 'CANCELLED' AND activity_date >= ? AND activity_date < ?
                GROUP BY CONVERT(char(7), activity_date, 126)
                ORDER BY period
                """, (rs, row) -> new MonthlyGrowth(rs.getString("period"), rs.getLong("registrations")),
                month.minusMonths(11).atStartOfDay(), month.plusMonths(1).atStartOfDay());
    }

    private List<TrainerRank> topTrainers(LocalDate today) {
        return jdbcTemplate.query("""
                SELECT TOP (4) t.id, t.full_name, t.specialties, t.experience_years,
                       COUNT_BIG(s.id) AS classes, COALESCE(SUM(s.booked_count), 0) AS booked,
                       COALESCE(SUM(s.capacity), 0) AS capacity
                FROM trainers t
                LEFT JOIN schedules s ON s.trainer_id = t.id AND s.status = 'SCHEDULED' AND s.start_time >= ?
                WHERE t.deleted = 0 AND t.status = 'ACTIVE'
                GROUP BY t.id, t.full_name, t.specialties, t.experience_years
                ORDER BY booked DESC, classes DESC, t.experience_years DESC, t.id
                """, (rs, row) -> new TrainerRank(rs.getLong("id"), rs.getString("full_name"),
                rs.getString("specialties"), rs.getInt("experience_years"), rs.getLong("classes"),
                rs.getLong("booked"), rs.getLong("capacity")), today.atStartOfDay());
    }

    private AdminDashboard buildAdminDashboard() {
        LocalDate today = LocalDate.now();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime now = LocalDateTime.now();

        long totalMembers = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0");
        long activeMembers = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0 AND status = 'ACTIVE'");
        long activeMemberships = queryCount("""
                SELECT COUNT(*) FROM memberships
                WHERE status = 'ACTIVE'
                  AND start_date IS NOT NULL AND start_date <= CAST(SYSDATETIME() AS DATE)
                  AND end_date IS NOT NULL AND end_date >= CAST(SYSDATETIME() AS DATE)
                """);
        long expiredMemberships = queryCount("SELECT COUNT(*) FROM memberships WHERE status = 'EXPIRED'");

        BigDecimal totalRevenue = querySum(
                "SELECT COALESCE(SUM(" + NET_REVENUE_EXPR + "), 0) FROM payments WHERE status IN ('SUCCESS', 'REFUNDED')");
        BigDecimal monthlyRevenue = querySum(
                "SELECT COALESCE(SUM(" + NET_REVENUE_EXPR + "), 0) FROM payments WHERE status IN ('SUCCESS', 'REFUNDED') AND paid_at >= ?", monthStart);

        long totalCheckIns = queryCount("SELECT COUNT(*) FROM check_ins WHERE status IN ('CHECKED_IN', 'CHECKED_OUT')");
        long todayCheckIns = queryCount(
                "SELECT COUNT(*) FROM check_ins WHERE status IN ('CHECKED_IN', 'CHECKED_OUT') AND check_in_time >= ?",
                todayStart);

        long totalSchedules = queryCount("SELECT COUNT(*) FROM schedules WHERE status = 'SCHEDULED'");
        long upcomingSchedules = queryCount(
                "SELECT COUNT(*) FROM schedules WHERE status = 'SCHEDULED' AND start_time > ?", now);

        Double avgUtil = jdbcTemplate.queryForObject(
                "SELECT COALESCE(AVG(CAST(booked_count AS FLOAT) * 100.0 / NULLIF(capacity, 0)), 0) FROM schedules WHERE status = 'SCHEDULED'",
                Double.class);
        double utilization = avgUtil != null
                ? BigDecimal.valueOf(avgUtil).setScale(2, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        return new AdminDashboard(
                totalMembers, activeMembers, activeMemberships, expiredMemberships,
                totalRevenue, monthlyRevenue, totalCheckIns, todayCheckIns,
                totalSchedules, upcomingSchedules, utilization
        );
    }

    private EmployeeDashboard buildEmployeeDashboard() {
        LocalDate today = LocalDate.now();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime todayEnd = today.plusDays(1).atStartOfDay().minusNanos(1);
        LocalDateTime now = LocalDateTime.now();

        long totalMembers = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0");
        long activeMembers = queryCount("SELECT COUNT(*) FROM members WHERE deleted = 0 AND status = 'ACTIVE'");
        long todaySchedulesCount = queryCount(
                "SELECT COUNT(*) FROM schedules WHERE status = 'SCHEDULED' AND start_time >= ? AND start_time <= ?",
                todayStart, todayEnd);
        long upcomingSchedulesCount = queryCount(
                "SELECT COUNT(*) FROM schedules WHERE status = 'SCHEDULED' AND start_time > ?", now);
        long todayCheckInsCount = queryCount(
                "SELECT COUNT(*) FROM check_ins WHERE status IN ('CHECKED_IN', 'CHECKED_OUT') AND check_in_time >= ?",
                todayStart);
        long currentlyCheckedInCount = queryCount(
                "SELECT COUNT(*) FROM check_ins WHERE status = 'CHECKED_IN' AND check_out_time IS NULL");

        List<ScheduleResponse> todaySchedules = scheduleRepository
                .searchSchedules(null, null, null, ScheduleStatus.SCHEDULED, todayStart, todayEnd,
                        PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "startTime")))
                .map(ScheduleResponse::from)
                .getContent();

        List<CheckInResponse> recentCheckIns = checkInRepository
                .searchCheckIns(null, null, null, false, null, null,
                        PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "checkInTime")))
                .map(CheckInResponse::from)
                .getContent();

        return new EmployeeDashboard(
                totalMembers, activeMembers, todaySchedulesCount, upcomingSchedulesCount,
                todayCheckInsCount, currentlyCheckedInCount, todaySchedules, recentCheckIns
        );
    }

    private MemberDashboard buildMemberDashboard() {
        Long userId = SecurityUtils.getCurrentUserId();
        Member member = memberRepository.findByUserIdWithUser(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên"));

        List<Membership> activeList = membershipRepository.findActiveByMemberId(member.getId(), LocalDate.now());
        MembershipResponse activeMs = activeList.isEmpty() ? null : MembershipResponse.from(activeList.getFirst());

        long upcomingBookingsCount = queryCount(
                """
                SELECT COUNT(*) FROM bookings b
                JOIN schedules s ON s.id = b.schedule_id
                WHERE b.member_id = ? AND b.status = 'BOOKED' AND s.start_time > ?
                """,
                member.getId(), LocalDateTime.now());
        long totalBookingsCount = queryCount("SELECT COUNT(*) FROM bookings WHERE member_id = ?", member.getId());
        BigDecimal totalPaidAmount = querySum(
                "SELECT COALESCE(SUM(" + NET_REVENUE_EXPR + "), 0) FROM payments WHERE member_id = ? AND status IN ('SUCCESS', 'REFUNDED')",
                member.getId());

        List<BookingResponse> upcomingBookings = bookingRepository
                .searchBookings(null, member.getId(), null, BookingStatus.BOOKED,
                        PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(BookingResponse::from)
                .getContent();

        List<PaymentResponse> recentPayments = paymentRepository
                .searchPayments(null, member.getId(), null, null, null,
                        PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(p -> PaymentResponse.from(p, null))
                .getContent();

        return new MemberDashboard(
                member.getMemberCode(),
                member.getStatus().name(),
                activeMs,
                upcomingBookingsCount,
                totalBookingsCount,
                totalPaidAmount,
                upcomingBookings,
                recentPayments
        );
    }

    private long queryCount(String sql, Object... args) {
        Long count = jdbcTemplate.queryForObject(sql, Long.class, args);
        return count != null ? count : 0L;
    }

    private BigDecimal querySum(String sql, Object... args) {
        BigDecimal sum = jdbcTemplate.queryForObject(sql, BigDecimal.class, args);
        return sum != null ? sum : BigDecimal.ZERO;
    }
}
