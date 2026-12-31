package com.gymmanagement.service.statistics;

import com.gymmanagement.dto.response.membership.MembershipResponse;
import com.gymmanagement.dto.response.payment.PaymentResponse;
import com.gymmanagement.dto.response.statistics.CheckInStatisticsResponse;
import com.gymmanagement.dto.response.statistics.CheckInStatisticsResponse.DailyCheckInItem;
import com.gymmanagement.dto.response.statistics.DashboardStatisticsResponse;
import com.gymmanagement.dto.response.statistics.DashboardStatisticsResponse.AdminDashboard;
import com.gymmanagement.dto.response.statistics.DashboardStatisticsResponse.EmployeeDashboard;
import com.gymmanagement.dto.response.statistics.DashboardStatisticsResponse.MemberDashboard;
import com.gymmanagement.dto.response.statistics.DashboardStatisticsResponse.MonthlyGrowth;
import com.gymmanagement.dto.response.statistics.DashboardStatisticsResponse.TrainerRank;
import com.gymmanagement.dto.response.statistics.MemberStatisticsResponse;
import com.gymmanagement.dto.response.statistics.RevenueStatisticsResponse;
import com.gymmanagement.dto.response.statistics.RevenueStatisticsResponse.MonthlyRevenueItem;
import com.gymmanagement.dto.response.training.BookingResponse;
import com.gymmanagement.dto.response.training.CheckInResponse;
import com.gymmanagement.dto.response.training.ScheduleResponse;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.CheckInRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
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
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StatisticsService {
    private final Clock clock;

    private static final String MEMBERS = "SELECT COUNT(*) FROM members WHERE deleted = 0";
    private static final String ACTIVE_MEMBERS = MEMBERS + " AND status = 'ACTIVE'";
    private static final String EXPIRED_MEMBERSHIPS =
            "SELECT COUNT(*) FROM memberships WHERE status = 'EXPIRED' AND start_date IS NOT NULL";
    private static final String SCHEDULED_CLASSES = "SELECT COUNT(*) FROM schedules WHERE status = 'SCHEDULED'";
    private static final String CHECK_INS = "SELECT COUNT(*) FROM check_ins WHERE NOT EXISTS (SELECT 1 FROM members excluded "
            + "WHERE excluded.id=check_ins.member_id AND excluded.exclude_from_statistics=1)";
    private static final String SUCCESSFUL_VISITS = CHECK_INS + " AND status <> 'DENIED'";
    private static final String VISITS_SINCE = SUCCESSFUL_VISITS + " AND check_in_time >= ?";
    private static final String CURRENT_VISITS = CHECK_INS + " AND status = 'CHECKED_IN' AND check_out_time IS NULL";

    // Receipts survive cancellation. Only actual historical debits reduce cash on their payment date.
    private static final String PAID = " FROM payments p WHERE p.status IN ('SUCCESS','REFUND_PENDING','REFUNDED') AND ";
    private static final String VERIFIED = PAID + PaymentRepository.VERIFIED_TRANSFER;
    private static final String REVENUE = "SELECT COALESCE(SUM(p.received_amount), 0)" + VERIFIED;
    private static final String RECEIPTS = " FROM (SELECT paid_at, received_amount amount, 1 receipt" + VERIFIED
            + " UNION ALL SELECT refunded_at, -refund_amount, 0" + VERIFIED
            + " AND p.status='REFUNDED' AND p.simulated_refund=0 AND p.refunded_at IS NOT NULL"
            + " AND p.refund_reference IS NOT NULL AND p.refund_confirmed_by IS NOT NULL"
            + " UNION ALL SELECT adjusted_at, -adjustment_amount, 0" + VERIFIED
            + " AND p.adjustment_amount>0) cash_flow WHERE 1=1";
    private static final String TOTAL_RECEIVED = "SELECT COALESCE(SUM(amount), 0)" + RECEIPTS;

    private static final String MEMBER_PAID = REVENUE + " AND p.member_id = ?";

    private final JdbcTemplate jdbcTemplate;

    public record Teaching(long id, String name, long lessons, long attended, long absent, long sessionPay) {}
    public record Operations(LocalDate from, LocalDate through, long expired, long renewed, long eligibleForReturn, long returned,
                             long seats, long reserved, long attended, long absent,
                             long sessionPay, List<Teaching> trainers) {}

    @Transactional(readOnly = true)
    public Operations operations(int months) {
        var now = LocalDateTime.now(clock);
        var today = now.toLocalDate();
        var from = today.withDayOfMonth(1).minusMonths(Math.clamp(months, 1, 24) - 1L);
        var end = today.plusDays(1).atStartOfDay();
        var renewal = jdbcTemplate.queryForMap("""
            SELECT COUNT(DISTINCT a.id) expired, COUNT(DISTINCT CASE WHEN b.id IS NOT NULL THEN a.id END) renewed
            FROM memberships a LEFT JOIN memberships b ON b.renewed_from_id=a.id AND b.start_date IS NOT NULL AND b.status IN ('ACTIVE','EXPIRED')
            WHERE a.status IN ('ACTIVE','EXPIRED') AND a.start_date IS NOT NULL AND a.pt_only=0 AND a.end_date>=? AND a.end_date<?
            """, from, today);
        // A member can have multiple expiries. Count them once if any 30-day window
        // closed in the reporting period and included a new pass.
        var returning = jdbcTemplate.queryForMap("""
            WITH cohort AS (
                SELECT member_id, end_date last_day FROM memberships
                WHERE status IN ('ACTIVE','EXPIRED') AND pt_only=0 AND start_date IS NOT NULL
                  AND end_date>=? AND end_date<=?
            )
            SELECT COUNT(DISTINCT c.member_id) eligible, COUNT(DISTINCT m.member_id) retained
            FROM cohort c LEFT JOIN memberships m ON m.member_id=c.member_id
              AND m.status IN ('ACTIVE','EXPIRED') AND m.pt_only=0
              AND m.start_date>c.last_day AND m.start_date<=DATEADD(day,30,c.last_day)
            """, from.minusDays(30), today.minusDays(31));
        var seats = jdbcTemplate.queryForMap("""
            SELECT COALESCE(SUM(capacity),0) seats, COALESCE(SUM(booked_count),0) reserved
            FROM schedules WHERE personal_training=0 AND status<>'CANCELLED' AND start_time>=? AND end_time<=?
            """, from, now);
        var roster = jdbcTemplate.queryForMap("""
            SELECT COUNT(CASE WHEN b.status='COMPLETED' THEN 1 END) attended,
                   COUNT(CASE WHEN b.status='NO_SHOW' THEN 1 END) absent
            FROM bookings b JOIN schedules s ON s.id=b.schedule_id
            WHERE s.start_time>=? AND s.end_time<=? AND s.status<>'CANCELLED'
            """, from, now);
        var teachers = jdbcTemplate.query("""
                SELECT t.id, t.full_name, COUNT(DISTINCT s.id),
                    COUNT(CASE WHEN b.status='COMPLETED' THEN 1 END),
                    COUNT(CASE WHEN b.status='NO_SHOW' THEN 1 END),
                    COALESCE(SUM(CASE WHEN s.personal_training=1 AND b.pt_trainer_id=t.id
                        AND b.pt_confirmed_at IS NOT NULL AND b.pt_confirmed_by IS NOT NULL THEN
                        CASE WHEN b.status='COMPLETED' THEN b.pt_session_rate
                             WHEN b.status='NO_SHOW' THEN CAST(ROUND(
                                 CAST(b.pt_session_rate AS decimal(20,0)) * b.pt_no_show_rate / 100.0, 0) AS bigint)
                        END END),0) AS session_pay
                FROM trainers t JOIN schedules s ON s.trainer_id=t.id
                LEFT JOIN bookings b ON b.schedule_id=s.id AND b.status<>'CANCELLED'
                WHERE s.status<>'CANCELLED' AND s.start_time>=? AND s.start_time<? AND s.end_time<=?
                GROUP BY t.id, t.full_name ORDER BY session_pay DESC,3 DESC,t.id
                """, (r,i) -> new Teaching(r.getLong(1),r.getString(2),r.getLong(3),r.getLong(4),
                        r.getLong(5),r.getLong(6)), from, end, now);
        long sessionPay = teachers.stream().map(Teaching::sessionPay).reduce(0L, Math::addExact);
        return new Operations(from,today, ((Number)renewal.get("expired")).longValue(),
                ((Number)renewal.get("renewed")).longValue(), ((Number)returning.get("eligible")).longValue(),
                ((Number)returning.get("retained")).longValue(), ((Number)seats.get("seats")).longValue(),
                ((Number)seats.get("reserved")).longValue(), ((Number)roster.get("attended")).longValue(),
                ((Number)roster.get("absent")).longValue(), sessionPay, teachers);
    }
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final ScheduleRepository scheduleRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final CheckInRepository checkInRepository;

    @Transactional(readOnly = true)
    public DashboardStatisticsResponse getDashboard() {
        Role role = SecurityUtils.getCurrentUserRole();
        LocalDate today = LocalDate.now(clock);
        return switch (role) {
            case ADMIN -> new DashboardStatisticsResponse(role, buildAdminDashboard(today), null, null,
                    membershipGrowth(today), topTrainers(today));
            case EMPLOYEE -> new DashboardStatisticsResponse(role, null, buildEmployeeDashboard(today), null,
                    membershipGrowth(today), topTrainers(today));
            case MEMBER -> new DashboardStatisticsResponse(role, null, null, buildMemberDashboard(), null, null);
            case TRAINER -> throw new ForbiddenException("HLV xem lịch dạy và thu nhập tại phân hệ PT");
        };
    }

    @Transactional(readOnly = true)
    public RevenueStatisticsResponse getRevenueStatistics(int months) {
        int safeMonths = Math.min(Math.max(months, 1), 24);
        LocalDate now = LocalDate.now(clock);
        LocalDate currentMonthStart = now.withDayOfMonth(1);
        LocalDate previousMonthStart = currentMonthStart.minusMonths(1);
        LocalDate fromDate = currentMonthStart.minusMonths(safeMonths - 1L);

        BigDecimal totalRevenue = querySum(REVENUE);
        BigDecimal currentMonthRevenue = querySum(REVENUE + " AND paid_at >= ?",
                currentMonthStart.atStartOfDay());
        BigDecimal previousMonthRevenue = querySum(REVENUE + " AND paid_at >= ? AND paid_at < ?",
                previousMonthStart.atStartOfDay(), currentMonthStart.atStartOfDay());
        BigDecimal totalReceived = querySum(TOTAL_RECEIVED);
        BigDecimal currentMonthReceived = querySum(TOTAL_RECEIVED + " AND paid_at >= ?", currentMonthStart.atStartOfDay());
        long totalTx = queryCount("SELECT COUNT(*)" + VERIFIED);

        List<MonthlyRevenueItem> breakdown = jdbcTemplate.query(
                "SELECT YEAR(paid_at) AS yr, MONTH(paid_at) AS mo, SUM(CASE WHEN receipt=1 THEN amount ELSE 0 END) AS rev, SUM(amount) AS net, SUM(receipt) AS cnt"
                + RECEIPTS + """
                AND paid_at >= ?
                GROUP BY YEAR(paid_at), MONTH(paid_at)
                ORDER BY yr ASC, mo ASC
                """,
                (rs, rowNum) -> new MonthlyRevenueItem(
                        rs.getInt("yr"),
                        rs.getInt("mo"),
                        rs.getBigDecimal("rev"),
                        rs.getBigDecimal("net"), rs.getLong("cnt")
                ),
                fromDate.atStartOfDay()
        );

        return new RevenueStatisticsResponse(
                totalRevenue,
                currentMonthRevenue,
                previousMonthRevenue,
                totalReceived, currentMonthReceived, totalTx,
                breakdown
        );
    }

    @Transactional(readOnly = true)
    public MemberStatisticsResponse getMemberStatistics() {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();

        long total = queryCount(MEMBERS);
        long active = queryCount(ACTIVE_MEMBERS);
        long inactive = queryCount(MEMBERS + " AND status = 'INACTIVE'");
        long suspended = queryCount(MEMBERS + " AND status = 'SUSPENDED'");
        long activeMs = countValidMemberships(today);
        long expiredMs = queryCount(EXPIRED_MEMBERSHIPS);
        long pendingMs = queryCount("SELECT COUNT(*) FROM memberships WHERE status='PENDING' AND confirmation_required=0");
        long proposals = queryCount("SELECT COUNT(*) FROM memberships WHERE status='PENDING' AND confirmation_required=1");
        long expiredOrders = queryCount("SELECT COUNT(*) FROM memberships WHERE status='EXPIRED' AND start_date IS NULL");
        long newThisMonth = queryCount(MEMBERS + " AND created_at >= ?", monthStart);

        return new MemberStatisticsResponse(total, active, inactive, suspended, activeMs, expiredMs, pendingMs, proposals, expiredOrders, newThisMonth);
    }

    @Transactional(readOnly = true)
    public CheckInStatisticsResponse getCheckInStatistics(int days) {
        int safeDays = Math.min(Math.max(days, 1), 60);
        LocalDate today = LocalDate.now(clock);
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime fromDate = today.minusDays(safeDays - 1L).atStartOfDay();

        long totalSuccess = queryCount(SUCCESSFUL_VISITS);
        long todaySuccess = queryCount(VISITS_SINCE, todayStart);
        long currentlyInside = queryCount(CURRENT_VISITS);
        long deniedToday = queryCount(CHECK_INS + " AND status = 'DENIED' AND check_in_time >= ?", todayStart);

        List<DailyCheckInItem> daily = jdbcTemplate.query(
                """
                SELECT CAST(check_in_time AS DATE) AS dt,
                       SUM(CASE WHEN status <> 'DENIED' THEN 1 ELSE 0 END) AS ok_cnt,
                       SUM(CASE WHEN status = 'DENIED' THEN 1 ELSE 0 END) AS denied_cnt
                FROM check_ins
                WHERE check_in_time >= ? AND NOT EXISTS
                    (SELECT 1 FROM members excluded WHERE excluded.id=check_ins.member_id AND excluded.exclude_from_statistics=1)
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
                WHERE status IN ('ACTIVE','EXPIRED') AND start_date IS NOT NULL AND activity_date >= ? AND activity_date < ?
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

    private AdminDashboard buildAdminDashboard(LocalDate today) {
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime now = LocalDateTime.now(clock);

        long totalMembers = queryCount(MEMBERS);
        long activeMembers = queryCount(ACTIVE_MEMBERS);
        long activeMemberships = countValidMemberships(today);
        long expiredMemberships = queryCount(EXPIRED_MEMBERSHIPS);

        BigDecimal totalRevenue = querySum(REVENUE);
        BigDecimal monthlyRevenue = querySum(REVENUE + " AND paid_at >= ?", monthStart);

        long totalCheckIns = queryCount(SUCCESSFUL_VISITS);
        long todayCheckIns = queryCount(VISITS_SINCE, todayStart);

        long totalSchedules = queryCount(SCHEDULED_CLASSES);
        long upcomingSchedules = queryCount(SCHEDULED_CLASSES + " AND start_time > ?", now);

        Double avgUtil = jdbcTemplate.queryForObject(
                "SELECT COALESCE(AVG(CAST(booked_count AS FLOAT) * 100.0 / NULLIF(capacity, 0)), 0) FROM schedules WHERE status = 'SCHEDULED'",
                Double.class);
        double utilization = avgUtil != null
                ? BigDecimal.valueOf(avgUtil).setScale(2, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        return new AdminDashboard(
                totalMembers, activeMembers, activeMemberships, expiredMemberships,
                totalRevenue, monthlyRevenue, querySum(TOTAL_RECEIVED + " AND paid_at >= ?", monthStart),
                totalCheckIns, todayCheckIns,
                totalSchedules, upcomingSchedules, utilization
        );
    }

    private long countValidMemberships(LocalDate today) {
        return queryCount("""
                SELECT COUNT(*) FROM memberships
                WHERE status = 'ACTIVE' AND ? BETWEEN start_date AND end_date AND (frozen_until IS NULL OR frozen_until < ?)
                """, today, today);
    }

    private EmployeeDashboard buildEmployeeDashboard(LocalDate today) {
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime todayEnd = today.plusDays(1).atStartOfDay().minusNanos(1);
        LocalDateTime now = LocalDateTime.now(clock);

        long totalMembers = queryCount(MEMBERS);
        long activeMembers = queryCount(ACTIVE_MEMBERS);
        long todaySchedulesCount = queryCount(SCHEDULED_CLASSES + " AND start_time >= ? AND start_time <= ?",
                todayStart, todayEnd);
        long upcomingSchedulesCount = queryCount(SCHEDULED_CLASSES + " AND start_time > ?", now);
        long todayCheckInsCount = queryCount(VISITS_SINCE, todayStart);
        long currentlyCheckedInCount = queryCount(CURRENT_VISITS);

        List<ScheduleResponse> todaySchedules = scheduleRepository
                .searchSchedules(null, null, null, ScheduleStatus.SCHEDULED, todayStart, todayEnd, null, null,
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

        LocalDateTime now = LocalDateTime.now(clock);
        List<Membership> activeList = membershipRepository.findActiveByMemberId(member.getId(), now.toLocalDate());
        MembershipResponse activeMs = activeList.stream().filter(m -> !m.isPtOnly()).findFirst()
                .or(() -> activeList.stream().findFirst()).map(m -> MembershipResponse.from(m, now.toLocalDate())).orElse(null);

        MembershipResponse pendingMs = membershipRepository.searchMemberships(null, member.getId(), null,
                        MembershipStatus.PENDING, false, PageRequest.of(0, 1, Sort.by(Sort.Direction.DESC, "createdAt")))
                .stream().findFirst().map(MembershipResponse::from).orElse(null);

        var upcoming = bookingRepository.upcomingForDashboard(member.getId(), now, PageRequest.of(0, 5));
        long totalBookingsCount = queryCount("SELECT COUNT(*) FROM bookings WHERE member_id = ?", member.getId());
        BigDecimal totalPaidAmount = querySum(MEMBER_PAID, member.getId());

        List<PaymentResponse> recentPayments = paymentRepository
                .searchPayments(null, member.getId(), null, null, null,
                        PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(p -> PaymentResponse.from(p, null))
                .getContent();

        return new MemberDashboard(
                member.getMemberCode(),
                member.getStatus().name(),
                activeMs,
                pendingMs,
                pendingMs != null && paymentRepository.countUnsettledReceipts(pendingMs.id()) > 0,
                activeMs == null && pendingMs == null && membershipRepository.hasExpiredPass(member.getId(), now.toLocalDate()),
                upcoming.getTotalElements(),
                totalBookingsCount,
                totalPaidAmount,
                upcoming.map(b -> BookingResponse.from(b, now, null)).getContent(),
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
