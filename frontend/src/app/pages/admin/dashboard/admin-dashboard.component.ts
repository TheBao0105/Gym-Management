import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule, formatDate } from '@angular/common';
import { RouterLink } from '@angular/router';
import { catchError, finalize, forkJoin, of } from 'rxjs';
import { GymApiService, toLocalIsoDateTime } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { GpIconComponent } from '../../../shared/components/icon/gp-icon.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  CheckInStatisticsDto,
  DashboardStatisticsDto,
  MemberStatisticsDto,
  ScheduleDto
} from '../../../core/models/api.models';

interface GrowthPoint {
  label: string;
  subLabel: string;
  count: number;
  x: number;
  y: number;
}

interface AttendanceBar {
  dayLabel: string;
  shortDate: string;
  count: number;
  heightPct: number;
  isToday: boolean;
}

@Component({
  selector: 'app-admin-dashboard',
  standalone: true,
  imports: [CommonModule, RouterLink, GpIconComponent, TranslatePipe],
  templateUrl: './admin-dashboard.component.html',
  styleUrl: './admin-dashboard.component.scss'
})
export class AdminDashboardComponent implements OnInit {
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly gymApi = inject(GymApiService);

  loading = signal(true);
  error = signal<string | null>(null);

  stats = signal<DashboardStatisticsDto | null>(null);
  memberStats = signal<MemberStatisticsDto | null>(null);
  checkInStats = signal<CheckInStatisticsDto | null>(null);
  todaySchedules = signal<ScheduleDto[]>([]);
  upcomingSchedules = signal<ScheduleDto[]>([]);

  growthRange = signal<6 | 12>(6);
  hoveredGrowthIndex = signal<number | null>(null);

  /* KPI Computed Values */
  readonly kpiTotalMembers = computed(() => {
    const s = this.stats();
    return s?.admin?.totalMembers ?? s?.employee?.totalMembers ?? this.memberStats()?.totalMembers ?? 0;
  });

  readonly kpiActiveMembers = computed(() => {
    const s = this.stats();
    return s?.admin?.activeMembers ?? s?.employee?.activeMembers ?? this.memberStats()?.activeMembers ?? 0;
  });

  readonly kpiActiveMemberships = computed(() => {
    const s = this.stats();
    return s?.admin?.activeMemberships ?? this.memberStats()?.activeMemberships ?? 0;
  });

  readonly activeMembershipRatio = computed(() => {
    const total = this.kpiTotalMembers();
    if (!total) return 0;
    return Math.min(100, Math.round((this.kpiActiveMemberships() / total) * 100));
  });

  readonly kpiTodayCheckIns = computed(() => {
    const s = this.stats();
    return s?.admin?.todayCheckIns ?? s?.employee?.todayCheckInsCount ?? this.checkInStats()?.todaySuccessfulCheckIns ?? 0;
  });

  readonly utilizationRate = computed(() => {
    const admRate = this.stats()?.admin?.roomUtilizationRate;
    if (admRate !== undefined && admRate !== null) {
      return admRate;
    }
    const list = this.displayedSchedules();
    if (!list.length) return 0;
    const sumCap = list.reduce((acc, item) => acc + (item.capacity || 0), 0);
    const sumBooked = list.reduce((acc, item) => acc + (item.bookedCount || 0), 0);
    return sumCap > 0 ? (sumBooked / sumCap) * 100 : 0;
  });

  readonly totalUpcomingClasses = computed(() => {
    const s = this.stats();
    return s?.admin?.upcomingSchedules ?? s?.employee?.upcomingSchedulesCount ?? this.upcomingSchedules().length;
  });

  /* Membership Growth Series */
  readonly growthPoints = computed<GrowthPoint[]>(() => {
    const monthsCount = this.growthRange();
    const now = new Date();
    const counts = new Map(this.stats()?.membershipGrowth?.map(item => [item.month, item.count]));
    const buckets: Omit<GrowthPoint, 'x' | 'y'>[] = [];

    for (let i = monthsCount - 1; i >= 0; i--) {
      const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
      const y = d.getFullYear();
      const m = d.getMonth() + 1;
      const key = `${y}-${String(m).padStart(2, '0')}`;
      buckets.push({
        label: this.i18n.t('dashboard.monthShort', { month: m }),
        subLabel: this.i18n.t('dashboard.monthYearFull', { month: m, year: y }),
        count: counts.get(key) ?? 0
      });
    }

    const maxCount = Math.max(...buckets.map((b) => b.count), 4);
    const leftX = 38;
    const rightX = 606;
    const topY = 30;
    const bottomY = 178;
    const spanX = buckets.length > 1 ? (rightX - leftX) / (buckets.length - 1) : 0;

    return buckets.map((b, idx) => {
      const x = Math.round((leftX + idx * spanX) * 10) / 10;
      const ratio = b.count / maxCount;
      const y = Math.round((bottomY - ratio * (bottomY - topY)) * 10) / 10;
      return { ...b, x, y };
    });
  });

  readonly growthLinePath = computed(() => {
    const pts = this.growthPoints();
    if (!pts.length) return '';
    if (pts.length === 1) return `M ${pts[0].x} ${pts[0].y}`;
    let d = `M ${pts[0].x} ${pts[0].y}`;
    for (let i = 0; i < pts.length - 1; i++) {
      const p0 = pts[i];
      const p1 = pts[i + 1];
      const cx = Math.round(((p0.x + p1.x) / 2) * 10) / 10;
      d += ` C ${cx} ${p0.y}, ${cx} ${p1.y}, ${p1.x} ${p1.y}`;
    }
    return d;
  });

  readonly growthAreaPath = computed(() => {
    const pts = this.growthPoints();
    const line = this.growthLinePath();
    if (!pts.length || !line) return '';
    const first = pts[0];
    const last = pts[pts.length - 1];
    return `${line} L ${last.x} 182 L ${first.x} 182 Z`;
  });

  readonly activeGrowthPoint = computed<GrowthPoint | null>(() => {
    const pts = this.growthPoints();
    if (!pts.length) return null;
    const idx = this.hoveredGrowthIndex();
    if (idx !== null && pts[idx]) return pts[idx];
    return pts[pts.length - 1];
  });

  readonly totalGrowthCount = computed(() =>
    this.growthPoints().reduce((sum, p) => sum + p.count, 0)
  );

  readonly currentMonthGrowthCount = computed(() => {
    const pts = this.growthPoints();
    return pts.length ? pts[pts.length - 1].count : 0;
  });

  /* Top Trainers Ranked */
  readonly topTrainers = computed(() =>
    (this.stats()?.topTrainers ?? []).map(t => ({
      ...t,
      initials: this.makeInitials(t.fullName),
      specialty: t.specialties?.split(/\r?\n/).filter(Boolean).slice(0, 2).join(' · ')
        || this.i18n.t('dashboard.defaultSpecialty'),
      utilizationPct: t.capacity > 0 ? Math.round(t.bookedTotal / t.capacity * 100) : 0
    }))
  );

  /* 7-Day Attendance Bars */
  readonly attendanceBars = computed<AttendanceBar[]>(() => {
    const breakdown = this.checkInStats()?.dailyBreakdown || [];
    const countMap = new Map<string, number>();
    for (const item of breakdown) {
      countMap.set(item.date.slice(0, 10), item.successfulCount || 0);
    }

    const today = new Date();
    const rawBars: Omit<AttendanceBar, 'heightPct'>[] = [];

    for (let i = 6; i >= 0; i--) {
      const d = new Date(today.getFullYear(), today.getMonth(), today.getDate() - i);
      const key = formatDate(d, 'yyyy-MM-dd', 'en-US');
      rawBars.push({
        dayLabel: this.i18n.shortWeekday(d.getDay()),
        shortDate: `${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}`,
        count: countMap.get(key) ?? 0,
        isToday: i === 0
      });
    }

    const max = Math.max(...rawBars.map((b) => b.count), 1);
    return rawBars.map((b) => ({
      ...b,
      heightPct: b.count === 0 ? 6 : Math.max(14, Math.round((b.count / max) * 100))
    }));
  });

  readonly weeklyTotalCheckIns = computed(() =>
    this.attendanceBars().reduce((sum, b) => sum + b.count, 0)
  );

  /* Today's Schedule (with graceful upcoming fallback if today has 0 classes) */
  readonly showingUpcomingFallback = computed(() => {
    return this.todaySchedules().length === 0 && this.upcomingSchedules().length > 0;
  });

  readonly displayedSchedules = computed<ScheduleDto[]>(() => {
    const todayList = this.todaySchedules();
    if (todayList.length > 0) {
      return todayList.slice(0, 5);
    }
    return this.upcomingSchedules().slice(0, 5);
  });

  ngOnInit(): void {
    this.loadDashboardData();
  }

  setGrowthRange(months: 6 | 12): void {
    this.growthRange.set(months);
    this.hoveredGrowthIndex.set(null);
  }

  loadDashboardData(): void {
    this.loading.set(true);
    this.error.set(null);

    const now = new Date();
    const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    const endOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 23, 59, 59);
    const loadSchedules = (from: Date, size: number, to?: Date) =>
      this.gymApi.getSchedules({
        status: 'SCHEDULED',
        fromTime: toLocalIsoDateTime(from),
        toTime: to && toLocalIsoDateTime(to),
        page: 0,
        size,
        sortBy: 'startTime',
        sortDir: 'asc'
      }).pipe(catchError(() => of({ content: [] as ScheduleDto[] })));

    forkJoin({
      dash: this.gymApi.getDashboardStats(),
      memStats: this.gymApi.getMemberStats().pipe(catchError(() => of(null))),
      chkStats: this.gymApi.getCheckInStats(7).pipe(catchError(() => of(null))),
      todaySchedPage: loadSchedules(startOfToday, 10, endOfToday),
      upcomingSchedPage: loadSchedules(now, 30)
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.stats.set(res.dash);
          this.memberStats.set(res.memStats);
          this.checkInStats.set(res.chkStats);
          const empToday = res.dash?.employee?.todaySchedules || [];
          this.todaySchedules.set(
            res.todaySchedPage.content?.length ? res.todaySchedPage.content : empToday
          );
          this.upcomingSchedules.set(res.upcomingSchedPage.content || []);
        },
        error: (err) => {
          this.error.set(err?.error?.message || this.i18n.t('dashboard.errorFallback'));
        }
      });
  }

  capacityPct(s: ScheduleDto): number {
    if (!s.capacity || s.capacity <= 0) return 0;
    return Math.min(100, Math.round(((s.bookedCount || 0) / s.capacity) * 100));
  }

  formatCompactVnd(amount: number | null | undefined): string {
    return this.i18n.formatCurrencyVnd(amount);
  }

  formatTime(iso: string): string {
    return this.i18n.formatTime(iso);
  }

  formatShortDate(iso: string): string {
    return this.i18n.formatDate(iso, { day: '2-digit', month: '2-digit' });
  }

  private makeInitials(fullName: string): string {
    const parts = (fullName || 'PT').trim().split(/\s+/);
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }
}
