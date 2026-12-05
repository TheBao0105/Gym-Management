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
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'statistics.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'statistics.subtitle' | t }}</p>
        </div>
        <div class="gp-tabs">
          <button type="button" class="gp-tab" [class.active]="months() === 3" (click)="changeMonths(3)">{{ 'statistics.monthsTab' | t: { count: 3 } }}</button>
          <button type="button" class="gp-tab" [class.active]="months() === 6" (click)="changeMonths(6)">{{ 'statistics.monthsTab' | t: { count: 6 } }}</button>
          <button type="button" class="gp-tab" [class.active]="months() === 12" (click)="changeMonths(12)">{{ 'statistics.monthsTab' | t: { count: 12 } }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'statistics.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'statistics.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadAll()">{{ 'common.retry' | t }}</button>
      </div>

      <ng-container *ngIf="!loading() && !error() && revenue() as rev">
        <!-- Revenue KPIs -->
        <div class="gp-kpi-grid">
          <div class="gp-card gp-kpi-card">
            <span class="gp-kpi-label">{{ 'statistics.totalRevenue' | t }}</span>
            <span class="gp-kpi-value tabular-nums">{{ rev.totalRevenue | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</span>
            <span class="gp-kpi-meta tabular-nums">{{ 'statistics.successfulTxCount' | t: { count: rev.totalSuccessfulTransactions } }}</span>
          </div>

          <div class="gp-card gp-kpi-card">
            <span class="gp-kpi-label">{{ 'statistics.currentMonthRevenue' | t }}</span>
            <span class="gp-kpi-value tabular-nums">{{ rev.currentMonthRevenue | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</span>
            <span class="gp-kpi-meta tabular-nums">{{ 'statistics.prevMonthPrefix' | t }} {{ rev.previousMonthRevenue | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</span>
          </div>

          <div class="gp-card gp-kpi-card" *ngIf="memberStats() as ms">
            <span class="gp-kpi-label">{{ 'statistics.activeNewMembers' | t }}</span>
            <span class="gp-kpi-value tabular-nums">{{ ms.activeMembers }}</span>
            <span class="gp-kpi-meta tabular-nums">{{ 'statistics.newMembersMeta' | t: { count: ms.newMembersThisMonth } }}</span>
          </div>

          <div class="gp-card gp-kpi-card" *ngIf="checkInStats() as cs">
            <span class="gp-kpi-label">{{ 'statistics.todayCheckins' | t }}</span>
            <span class="gp-kpi-value tabular-nums">{{ cs.todaySuccessfulCheckIns }}</span>
            <span class="gp-kpi-meta tabular-nums">{{ 'statistics.inClubDeniedMeta' | t: { inClub: cs.currentlyCheckedIn, denied: cs.deniedToday } }}</span>
          </div>
        </div>

        <!-- Monthly Revenue Bar Chart -->
        <div class="gp-card gp-card-pad" style="margin-bottom: 20px;">
          <div class="gp-card-head">
            <h3>{{ 'statistics.revenueChartTitle' | t: { months: months() } }}</h3>
            <span class="gp-cell-sub">{{ 'statistics.unitVnd' | t }}</span>
          </div>

          <div *ngIf="!rev.monthlyBreakdown.length" class="gp-empty-inline">
            {{ 'statistics.emptyMonthlyRevenue' | t }}
          </div>

          <div class="gp-chart-bars" *ngIf="rev.monthlyBreakdown.length">
            <div class="gp-bar-col" *ngFor="let item of rev.monthlyBreakdown">
              <div class="gp-bar-value tabular-nums">{{ shortCurrency(item.revenue) }}</div>
              <div class="gp-bar-track">
                <div
                  class="gp-bar-fill"
                  [style.height.%]="barPercent(item.revenue, maxRevenue())"
                  [title]="(item.revenue | number:'1.0-0') + ' ' + ('common.currencySymbol' | t) + ' (' + item.transactionCount + ' ' + ('statistics.txShortUnit' | t) + ')'"
                ></div>
              </div>
              <div class="gp-bar-label tabular-nums">{{ item.month }}/{{ item.year }}</div>
            </div>
          </div>
        </div>

        <!-- Member & Check-in Breakdown -->
        <div class="gp-two-col">
          <div class="gp-card gp-card-pad" *ngIf="memberStats() as ms">
            <h3 class="gp-section-title">{{ 'statistics.memberBreakdownTitle' | t }}</h3>
            <div class="gp-stat-list">
              <div class="gp-stat-item">
                <span>{{ 'statistics.totalRegisteredMembers' | t }}</span>
                <strong class="tabular-nums">{{ ms.totalMembers }}</strong>
              </div>
              <div class="gp-stat-item">
                <span>{{ 'statistics.activeMembersRow' | t }}</span>
                <strong class="tabular-nums gp-text-success">{{ ms.activeMembers }}</strong>
              </div>
              <div class="gp-stat-item">
                <span>{{ 'statistics.inactiveSuspendedRow' | t }}</span>
                <strong class="tabular-nums">{{ ms.inactiveMembers + ms.suspendedMembers }}</strong>
              </div>
              <div class="gp-stat-item">
                <span>{{ 'statistics.activeMembershipsRow' | t }}</span>
                <strong class="tabular-nums gp-text-primary">{{ ms.activeMemberships }}</strong>
              </div>
              <div class="gp-stat-item">
                <span>{{ 'statistics.pendingMembershipsRow' | t }}</span>
                <strong class="tabular-nums">{{ ms.pendingMemberships }}</strong>
              </div>
              <div class="gp-stat-item">
                <span>{{ 'statistics.expiredMembershipsRow' | t }}</span>
                <strong class="tabular-nums">{{ ms.expiredMemberships }}</strong>
              </div>
            </div>
          </div>

          <div class="gp-card gp-card-pad" *ngIf="checkInStats() as cs">
            <div class="gp-card-head">
              <h3 class="gp-section-title" style="margin:0;">{{ 'statistics.recentCheckinsTitle' | t }}</h3>
              <select class="gp-select" style="width:120px;" [(ngModel)]="days" (change)="loadCheckInStats()">
                <option [ngValue]="7">{{ 'statistics.daysOption' | t: { count: 7 } }}</option>
                <option [ngValue]="14">{{ 'statistics.daysOption' | t: { count: 14 } }}</option>
                <option [ngValue]="30">{{ 'statistics.daysOption' | t: { count: 30 } }}</option>
              </select>
            </div>
            <div class="gp-table-wrap">
              <table class="gp-table">
                <thead>
                  <tr>
                    <th>{{ 'statistics.colDate' | t }}</th>
                    <th>{{ 'statistics.colValid' | t }}</th>
                    <th>{{ 'statistics.colDenied' | t }}</th>
                  </tr>
                </thead>
                <tbody>
                  <tr *ngFor="let d of cs.dailyBreakdown">
                    <td class="tabular-nums">{{ d.date }}</td>
                    <td class="tabular-nums"><strong>{{ d.successfulCount }}</strong></td>
                    <td class="tabular-nums">{{ d.deniedCount }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </ng-container>
    </div>
  `,
  styles: [`
    .gp-card-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 16px;
      gap: 12px;
    }
    .gp-card-head h3, .gp-section-title {
      font-size: 1rem;
      font-weight: 700;
      color: var(--gp-heading);
      margin-bottom: 14px;
    }
    .gp-card-head h3 { margin-bottom: 0; }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); }
    .gp-chart-bars {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(56px, 1fr));
      gap: 12px;
      align-items: end;
      padding-top: 12px;
    }
    .gp-bar-col {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 6px;
    }
    .gp-bar-value {
      font-size: 0.72rem;
      font-weight: 600;
      color: var(--gp-muted);
    }
    .gp-bar-track {
      width: 100%;
      max-width: 46px;
      height: 170px;
      background: var(--gp-primary-soft);
      border-radius: 8px;
      display: flex;
      align-items: flex-end;
      overflow: hidden;
    }
    .gp-bar-fill {
      width: 100%;
      background: var(--gp-primary);
      border-radius: 6px 6px 0 0;
      min-height: 4px;
      transition: height 0.3s ease;
    }
    .gp-bar-label {
      font-size: 0.75rem;
      font-weight: 600;
      color: var(--gp-heading);
    }
    .gp-two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 18px;
      align-items: start;
    }
    .gp-stat-list {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .gp-stat-item {
      display: flex;
      justify-content: space-between;
      font-size: 0.875rem;
      padding-bottom: 10px;
      border-bottom: 1px solid #f1f5f9;
      color: var(--gp-muted);
    }
    .gp-stat-item strong { color: var(--gp-heading); }
    .gp-text-success { color: var(--gp-success-text) !important; }
    .gp-text-primary { color: var(--gp-primary) !important; }
    .gp-empty-inline { text-align: center; color: var(--gp-muted); padding: 20px 0; }
    @media (max-width: 900px) {
      .gp-two-col { grid-template-columns: 1fr; }
    }
  `]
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
