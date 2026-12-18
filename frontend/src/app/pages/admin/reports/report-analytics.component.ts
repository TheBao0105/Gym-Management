import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  CheckInStatisticsDto,
  MemberStatisticsDto,
  RevenueStatisticsDto
} from '../../../core/models/api.models';
import { forkJoin, finalize } from 'rxjs';

@Component({
  selector: 'app-report-analytics',
  standalone: true,
  imports: [CommonModule, FormsModule, TranslatePipe],
  templateUrl: './report-analytics.component.html',
  styleUrl: './report-analytics.component.scss'
})
export class ReportAnalyticsComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);

  months = signal(6);
  days = 7;

  loading = signal(true);
  error = signal<string | null>(null);
  revenue = signal<RevenueStatisticsDto | null>(null);
  memberStats = signal<MemberStatisticsDto | null>(null);
  checkInStats = signal<CheckInStatisticsDto | null>(null);

  maxRevenue = computed(() => {
    const list = this.revenue()?.monthlyBreakdown || [];
    return list.reduce((max, x) => Math.max(max, Number(x.revenue || 0)), 0) || 1;
  });

  ngOnInit(): void {
    this.loadAll();
  }

  changeMonths(m: number): void {
    this.months.set(m);
    this.loadAll();
  }

  loadAll(): void {
    this.loading.set(true);
    this.error.set(null);
    forkJoin({
      rev: this.gymApi.getRevenueStats(this.months()),
      mem: this.gymApi.getMemberStats(),
      chk: this.gymApi.getCheckInStats(this.days)
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ rev, mem, chk }) => {
          this.revenue.set(rev);
          this.memberStats.set(mem);
          this.checkInStats.set(chk);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('statistics.errorFallback'))
      });
  }

  loadCheckInStats(): void {
    this.gymApi.getCheckInStats(this.days).subscribe({
      next: (chk) => this.checkInStats.set(chk)
    });
  }

  barPercent(value: number, max: number): number {
    if (!max || !value) return 2;
    return Math.max(6, Math.round((Number(value) / max) * 100));
  }

  shortCurrency(v: number): string {
    if (!v) return '0';
    if (v >= 1_000_000) return (v / 1_000_000).toFixed(1).replace(/\.0$/, '') + 'M';
    if (v >= 1_000) return Math.round(v / 1_000) + 'K';
    return String(v);
  }
}
