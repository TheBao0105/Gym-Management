import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { catchError, finalize, forkJoin, of } from 'rxjs';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { GpIconComponent } from '../../../shared/components/icon/gp-icon.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  CheckInStatisticsDto,
  DashboardStatisticsDto,
  MemberStatisticsDto,
  MembershipDto,
  ScheduleDto,
  TrainerDto
} from '../../../core/models/api.models';

interface GrowthPoint {
  key: string;
  label: string;
  subLabel: string;
  count: number;
  x: number;
  y: number;
}

interface AttendanceBar {
  dateKey: string;
  dayLabel: string;
  shortDate: string;
  count: number;
  heightPct: number;
  isToday: boolean;
}

interface RankedTrainer {
  id: number;
  fullName: string;
  initials: string;
  specialty: string;
  experienceYears: number;
  classCount: number;
  bookedTotal: number;
  utilizationPct: number;
}

@Component({
  selector: 'app-admin-dashboard',
  standalone: true,
  imports: [CommonModule, RouterLink, GpIconComponent, TranslatePipe],
  template: `
    <div class="gp-dash">
      <!-- Top Quick Action Strip -->
      <div class="gp-dash-topbar">
        <div class="gp-dash-welcome">
          <h1 class="gp-dash-heading">{{ 'dashboard.heading' | t }}</h1>
          <p class="gp-dash-desc">
            {{ 'dashboard.description' | t }}
          </p>
        </div>
        <div class="gp-dash-actions">
          <button
            type="button"
            class="btn btn-secondary btn-sm"
            [disabled]="loading()"
            (click)="loadDashboardData()"
          >
            <app-gp-icon name="refresh" [size]="15"></app-gp-icon>
            <span>{{ 'common.refresh' | t }}</span>
          </button>
          <a routerLink="/admin/payments" class="btn btn-outline btn-sm">
            <app-gp-icon name="payments" [size]="15"></app-gp-icon>
            <span>{{ 'dashboard.managePayments' | t }}</span>
          </a>
          <a routerLink="/admin/qr-checkin" class="btn btn-primary btn-sm">
            <app-gp-icon name="qr" [size]="15"></app-gp-icon>
            <span>{{ 'dashboard.scanQrCheckin' | t }}</span>
          </a>
        </div>
      </div>

      <!-- Loading Skeleton -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'dashboard.loadingTitle' | t }}</h3>
        <p>{{ 'dashboard.loadingDesc' | t }}</p>
      </div>

      <!-- Error State -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'dashboard.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadDashboardData()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- DASHBOARD CONTENT -->
      <ng-container *ngIf="!loading() && !error() && stats()">
        <!-- 1. FOUR OVERVIEW STAT CARDS -->
        <section class="gp-stat-grid" [attr.aria-label]="'dashboard.kpiAria' | t">
          <!-- Stat 1: Total Members -->
          <a routerLink="/admin/members" class="gp-stat-card">
            <div class="gp-stat-top">
              <span class="gp-stat-label">{{ 'dashboard.totalMembers' | t }}</span>
              <span class="gp-icon-tile">
                <app-gp-icon name="users" [size]="19"></app-gp-icon>
              </span>
            </div>
            <div class="gp-stat-value tabular-nums">{{ kpiTotalMembers() | number:'1.0-0' }}</div>
            <div class="gp-stat-foot">
              <span class="gp-stat-pill">
                <app-gp-icon name="trend-up" [size]="13"></app-gp-icon>
                {{ 'dashboard.newThisMonth' | t: { count: memberStats()?.newMembersThisMonth ?? 0 } }}
              </span>
              <span class="gp-stat-sub tabular-nums">{{ 'dashboard.activeCount' | t: { count: kpiActiveMembers() } }}</span>
            </div>
          </a>

          <!-- Stat 2: Active Memberships -->
          <a routerLink="/admin/memberships" class="gp-stat-card">
            <div class="gp-stat-top">
              <span class="gp-stat-label">{{ 'dashboard.activeMemberships' | t }}</span>
              <span class="gp-icon-tile">
                <app-gp-icon name="membership" [size]="19"></app-gp-icon>
              </span>
            </div>
            <div class="gp-stat-value tabular-nums">{{ kpiActiveMemberships() | number:'1.0-0' }}</div>
            <div class="gp-stat-foot">
              <span class="gp-stat-pill">
                {{ 'dashboard.activeRatio' | t: { pct: activeMembershipRatio() } }}
              </span>
              <span class="gp-stat-sub tabular-nums">
                {{ 'dashboard.pendingCount' | t: { count: memberStats()?.pendingMemberships ?? 0 } }}
              </span>
            </div>
          </a>

          <!-- Stat 3: Monthly Revenue (Admin) / Today's Classes (Employee) -->
          <a
            *ngIf="stats()?.admin as adm; else empThirdCard"
            routerLink="/admin/payments"
            class="gp-stat-card"
          >
            <div class="gp-stat-top">
              <span class="gp-stat-label">{{ 'dashboard.monthlyRevenue' | t }}</span>
              <span class="gp-icon-tile">
                <app-gp-icon name="revenue" [size]="19"></app-gp-icon>
              </span>
            </div>
            <div class="gp-stat-value tabular-nums">{{ formatCompactVnd(adm.monthlyRevenue) }}</div>
            <div class="gp-stat-foot">
              <span class="gp-stat-pill">{{ 'dashboard.thisMonth' | t }}</span>
              <span class="gp-stat-sub tabular-nums">
                {{ 'dashboard.totalRevenueSub' | t: { amount: formatCompactVnd(adm.totalRevenue) } }}
              </span>
            </div>
          </a>
          <ng-template #empThirdCard>
            <a routerLink="/admin/schedule" class="gp-stat-card">
              <div class="gp-stat-top">
                <span class="gp-stat-label">{{ 'dashboard.todayClasses' | t }}</span>
                <span class="gp-icon-tile">
                  <app-gp-icon name="calendar" [size]="19"></app-gp-icon>
                </span>
              </div>
              <div class="gp-stat-value tabular-nums">{{ stats()?.employee?.todaySchedulesCount ?? 0 }}</div>
              <div class="gp-stat-foot">
                <span class="gp-stat-pill">{{ 'dashboard.todaySchedulePill' | t }}</span>
                <span class="gp-stat-sub tabular-nums">
                  {{ 'dashboard.upcomingClassesSub' | t: { count: stats()?.employee?.upcomingSchedulesCount ?? 0 } }}
                </span>
              </div>
            </a>
          </ng-template>

          <!-- Stat 4: Today's Check-ins -->
          <a routerLink="/admin/qr-checkin" class="gp-stat-card">
            <div class="gp-stat-top">
              <span class="gp-stat-label">{{ 'dashboard.todayCheckins' | t }}</span>
              <span class="gp-icon-tile">
                <app-gp-icon name="activity" [size]="19"></app-gp-icon>
              </span>
            </div>
            <div class="gp-stat-value tabular-nums">{{ kpiTodayCheckIns() | number:'1.0-0' }}</div>
            <div class="gp-stat-foot">
              <span class="gp-stat-pill">
                {{ 'dashboard.inClubCount' | t: { count: checkInStats()?.currentlyCheckedIn ?? stats()?.employee?.currentlyCheckedInCount ?? 0 } }}
              </span>
              <span class="gp-stat-sub tabular-nums">
                {{ 'dashboard.sevenDaysCheckins' | t: { count: weeklyTotalCheckIns() } }}
              </span>
            </div>
          </a>
        </section>

        <!-- 2. MIDDLE ROW: MEMBERSHIP GROWTH CHART + TOP TRAINERS -->
        <section class="gp-mid-grid">
          <!-- Membership Growth Card -->
          <div class="gp-card gp-panel">
            <div class="gp-panel-head">
              <div>
                <h2 class="gp-panel-title">{{ 'dashboard.membershipGrowth' | t }}</h2>
                <p class="gp-panel-sub">
                  {{ 'dashboard.membershipGrowthSub' | t: { months: growthRange() } }}
                </p>
              </div>
              <div class="gp-tabs">
                <button
                  type="button"
                  class="gp-tab"
                  [class.active]="growthRange() === 6"
                  (click)="setGrowthRange(6)"
                >
                  {{ 'dashboard.range6M' | t }}
                </button>
                <button
                  type="button"
                  class="gp-tab"
                  [class.active]="growthRange() === 12"
                  (click)="setGrowthRange(12)"
                >
                  {{ 'dashboard.range12M' | t }}
                </button>
              </div>
            </div>

            <div class="gp-growth-summary">
              <div class="gp-growth-metric">
                <span class="gp-growth-k">{{ 'dashboard.periodTotal' | t }}</span>
                <strong class="gp-growth-v tabular-nums">{{ 'dashboard.packagesUnit' | t: { count: totalGrowthCount() } }}</strong>
              </div>
              <div class="gp-growth-divider"></div>
              <div class="gp-growth-metric">
                <span class="gp-growth-k">{{ 'dashboard.currentMonth' | t }}</span>
                <strong class="gp-growth-v tabular-nums">{{ 'dashboard.packagesUnit' | t: { count: currentMonthGrowthCount() } }}</strong>
              </div>
              <div class="gp-growth-divider"></div>
              <div class="gp-growth-metric">
                <span class="gp-growth-k">{{ 'dashboard.activeNow' | t }}</span>
                <strong class="gp-growth-v is-blue tabular-nums">{{ 'dashboard.packagesUnit' | t: { count: kpiActiveMemberships() } }}</strong>
              </div>
            </div>

            <!-- SVG Smooth Blue Ocean Line & Area Chart -->
            <div class="gp-line-chart-wrap">
              <svg
                class="gp-line-svg"
                viewBox="0 0 640 220"
                preserveAspectRatio="none"
                role="img"
                [attr.aria-label]="'dashboard.growthChartAria' | t"
              >
                <defs>
                  <linearGradient id="gpBlueOceanArea" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stop-color="#1685E8" stop-opacity="0.20" />
                    <stop offset="100%" stop-color="#55B6F5" stop-opacity="0.01" />
                  </linearGradient>
                </defs>

                <!-- Horizontal subtle grid lines -->
                <line x1="28" y1="26" x2="616" y2="26" class="gp-grid-line" />
                <line x1="28" y1="78" x2="616" y2="78" class="gp-grid-line" />
                <line x1="28" y1="130" x2="616" y2="130" class="gp-grid-line" />
                <line x1="28" y1="182" x2="616" y2="182" class="gp-grid-baseline" />

                <!-- Area fill -->
                <path *ngIf="growthAreaPath()" [attr.d]="growthAreaPath()" fill="url(#gpBlueOceanArea)" />

                <!-- Smooth curve line -->
                <path
                  *ngIf="growthLinePath()"
                  [attr.d]="growthLinePath()"
                  fill="none"
                  stroke="#1685E8"
                  stroke-width="2.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                />

                <!-- Data points -->
                <g *ngFor="let pt of growthPoints(); let idx = index">
                  <circle
                    [attr.cx]="pt.x"
                    [attr.cy]="pt.y"
                    [attr.r]="hoveredGrowthIndex() === idx ? 6 : 4.2"
                    fill="#FFFFFF"
                    stroke="#1685E8"
                    stroke-width="2.6"
                    class="gp-chart-dot"
                    (mouseenter)="hoveredGrowthIndex.set(idx)"
                    (mouseleave)="hoveredGrowthIndex.set(null)"
                  />
                </g>
              </svg>

              <!-- Interactive Tooltip Pill -->
              <div
                class="gp-chart-tooltip tabular-nums"
                *ngIf="activeGrowthPoint() as activePt"
              >
                <span>{{ activePt.subLabel }}:</span>
                <strong>{{ 'dashboard.registrationsUnit' | t: { count: activePt.count } }}</strong>
              </div>

              <!-- X-Axis Month Labels -->
              <div
                class="gp-x-labels"
                [style.grid-template-columns]="'repeat(' + growthPoints().length + ', minmax(0, 1fr))'"
              >
                <button
                  type="button"
                  class="gp-x-label-btn"
                  *ngFor="let pt of growthPoints(); let idx = index"
                  [class.is-active]="hoveredGrowthIndex() === idx"
                  (mouseenter)="hoveredGrowthIndex.set(idx)"
                  (mouseleave)="hoveredGrowthIndex.set(null)"
                >
                  <span class="gp-x-val tabular-nums">{{ pt.count }}</span>
                  <span class="gp-x-mo">{{ pt.label }}</span>
                </button>
              </div>
            </div>
          </div>

          <!-- Top Trainers Card -->
          <div class="gp-card gp-panel">
            <div class="gp-panel-head">
              <div>
                <h2 class="gp-panel-title">{{ 'dashboard.topTrainers' | t }}</h2>
                <p class="gp-panel-sub">{{ 'dashboard.topTrainersSub' | t }}</p>
              </div>
              <a routerLink="/admin/trainers" class="gp-view-link">
                <span>{{ 'common.viewAll' | t }}</span>
                <app-gp-icon name="arrow-right" [size]="14"></app-gp-icon>
              </a>
            </div>

            <div class="gp-empty-inline" *ngIf="!topTrainers().length">
              {{ 'dashboard.emptyTrainers' | t }}
            </div>

            <div class="gp-trainer-list" *ngIf="topTrainers().length">
              <div class="gp-trainer-row" *ngFor="let tr of topTrainers(); let i = index">
                <div class="gp-trainer-avatar" [class.is-top]="i === 0">
                  {{ tr.initials }}
                </div>

                <div class="gp-trainer-info">
                  <div class="gp-trainer-name-row">
                    <span class="gp-trainer-name">{{ tr.fullName }}</span>
                    <span class="gp-trainer-exp tabular-nums" *ngIf="tr.experienceYears > 0">
                      {{ 'common.yearsExp' | t: { years: tr.experienceYears } }}
                    </span>
                  </div>
                  <div class="gp-trainer-spec">{{ tr.specialty }}</div>
                  <div class="gp-trainer-bar-track">
                    <div
                      class="gp-trainer-bar-fill"
                      [style.width.%]="tr.utilizationPct"
                    ></div>
                  </div>
                </div>

                <div class="gp-trainer-stats tabular-nums">
                  <strong class="gp-trainer-booked">{{ 'dashboard.trainerBookedCount' | t: { count: tr.bookedTotal } }}</strong>
                  <span class="gp-trainer-classes">{{ 'dashboard.trainerClassCount' | t: { count: tr.classCount } }}</span>
                </div>
              </div>
            </div>
          </div>
        </section>

        <!-- 3. BOTTOM ROW: CLASS/MEMBER ATTENDANCE + TODAY'S SCHEDULE -->
        <section class="gp-bot-grid">
          <!-- Class / Member Attendance Card -->
          <div class="gp-card gp-panel">
            <div class="gp-panel-head">
              <div>
                <h2 class="gp-panel-title">{{ 'dashboard.attendanceTitle' | t }}</h2>
                <p class="gp-panel-sub">{{ 'dashboard.attendanceSub' | t }}</p>
              </div>
              <a
                *ngIf="auth.isAdmin()"
                routerLink="/admin/reports"
                class="gp-view-link"
              >
                <span>{{ 'dashboard.analyticsLink' | t }}</span>
                <app-gp-icon name="arrow-right" [size]="14"></app-gp-icon>
              </a>
            </div>

            <!-- 7-Day Blue Ocean Column Chart -->
            <div class="gp-att-chart">
              <div class="gp-att-col" *ngFor="let bar of attendanceBars()">
                <span class="gp-att-count tabular-nums">{{ bar.count }}</span>
                <div class="gp-att-track">
                  <div
                    class="gp-att-fill"
                    [class.is-today]="bar.isToday"
                    [style.height.%]="bar.heightPct"
                  ></div>
                </div>
                <span class="gp-att-day" [class.is-today]="bar.isToday">{{ bar.dayLabel }}</span>
                <span class="gp-att-date tabular-nums">{{ bar.shortDate }}</span>
              </div>
            </div>

            <!-- Utilization Footer Box -->
            <div class="gp-util-box">
              <div class="gp-util-row">
                <div>
                  <div class="gp-util-title">{{ 'dashboard.utilizationTitle' | t }}</div>
                  <div class="gp-util-sub tabular-nums">
                    {{ 'dashboard.utilizationSub' | t: { classes: totalUpcomingClasses(), checkins: weeklyTotalCheckIns() } }}
                  </div>
                </div>
                <span class="gp-util-pct tabular-nums">{{ utilizationRate() | number:'1.0-1' }}%</span>
              </div>
              <div class="gp-progress-track">
                <div
                  class="gp-progress-bar"
                  [style.width.%]="utilizationRate() > 100 ? 100 : utilizationRate()"
                ></div>
              </div>
            </div>
          </div>

          <!-- Today's Schedule Card -->
          <div class="gp-card gp-panel">
            <div class="gp-panel-head">
              <div>
                <div class="gp-title-with-pill">
                  <h2 class="gp-panel-title">{{ 'dashboard.todaySchedule' | t }}</h2>
                  <span class="gp-badge gp-badge-info tabular-nums">
                    {{ displayedSchedules().length }} {{ 'common.classes' | t }}
                  </span>
                </div>
                <p class="gp-panel-sub">
                  {{ (showingUpcomingFallback() ? 'dashboard.scheduleFallbackSub' : 'dashboard.scheduleTodaySub') | t }}
                </p>
              </div>
              <a routerLink="/admin/schedule" class="btn btn-outline btn-sm">
                <app-gp-icon name="calendar" [size]="14"></app-gp-icon>
                <span>{{ 'dashboard.manageSchedule' | t }}</span>
              </a>
            </div>

            <div class="gp-empty-inline" *ngIf="!displayedSchedules().length">
              {{ 'dashboard.emptySchedule' | t }}
            </div>

            <div class="gp-sched-list" *ngIf="displayedSchedules().length">
              <div class="gp-sched-item" *ngFor="let s of displayedSchedules()">
                <div class="gp-sched-time tabular-nums">
                  <span class="gp-sched-start">{{ formatTime(s.startTime) }}</span>
                  <span class="gp-sched-end">{{ formatTime(s.endTime) }}</span>
                  <span class="gp-sched-day" *ngIf="showingUpcomingFallback()">
                    {{ formatShortDate(s.startTime) }}
                  </span>
                </div>

                <div class="gp-sched-main">
                  <div class="gp-sched-title-row">
                    <span class="gp-sched-title">{{ s.title }}</span>
                    <span class="gp-sched-cat" *ngIf="s.category">{{ s.category }}</span>
                  </div>
                  <div class="gp-sched-meta">
                    <span class="gp-sched-meta-item">
                      <app-gp-icon name="dumbbell" [size]="13"></app-gp-icon>
                      {{ s.trainerName || ('common.unknownTrainer' | t) }}
                    </span>
                    <span class="gp-sched-dot">·</span>
                    <span class="gp-sched-meta-item">
                      <app-gp-icon name="map-pin" [size]="13"></app-gp-icon>
                      {{ s.roomName }}
                    </span>
                  </div>
                </div>

                <div class="gp-sched-cap tabular-nums">
                  <div class="gp-sched-cap-top">
                    <strong>{{ s.bookedCount }}/{{ s.capacity }}</strong>
                    <span>{{ 'common.spots' | t }}</span>
                  </div>
                  <div class="gp-sched-mini-track">
                    <div
                      class="gp-sched-mini-fill"
                      [style.width.%]="capacityPct(s)"
                    ></div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>
      </ng-container>
    </div>
  `,
  styles: [`
    .gp-dash {
      display: flex;
      flex-direction: column;
      gap: 20px;
      max-width: 1440px;
      margin: 0 auto;
    }

    .gp-dash-topbar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 16px;
      flex-wrap: wrap;
    }

    .gp-dash-heading {
      font-size: 22px;
      font-weight: 700;
      color: var(--gp-heading);
      line-height: 1.25;
    }

    .gp-dash-desc {
      font-size: 13.5px;
      color: var(--gp-muted);
      margin-top: 3px;
    }

    .gp-dash-actions {
      display: flex;
      align-items: center;
      gap: 10px;
      flex-wrap: wrap;
    }

    /* 1. FOUR STAT CARDS */
    .gp-stat-grid {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: 18px;
    }

    .gp-stat-card {
      background: var(--gp-surface);
      border: 1px solid var(--gp-border);
      border-radius: var(--gp-radius-lg);
      padding: 20px 22px;
      box-shadow: var(--gp-shadow-sm);
      display: flex;
      flex-direction: column;
      gap: 10px;
      text-decoration: none;
      color: inherit;
      transition: transform var(--gp-transition), border-color var(--gp-transition), box-shadow var(--gp-transition);
      min-width: 0;
    }

    .gp-stat-card:hover {
      transform: translateY(-2px);
      border-color: var(--gp-primary-border);
      box-shadow: var(--gp-shadow-md);
    }

    .gp-stat-top {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
    }

    .gp-stat-label {
      font-size: 13px;
      font-weight: 600;
      color: var(--gp-muted);
    }

    .gp-stat-value {
      font-size: 27px;
      font-weight: 700;
      color: var(--gp-heading);
      line-height: 1.15;
      letter-spacing: -0.02em;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .gp-stat-foot {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      margin-top: 2px;
      flex-wrap: wrap;
    }

    .gp-stat-pill {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 9px;
      border-radius: 999px;
      background: var(--gp-primary-soft);
      color: var(--gp-primary);
      font-size: 11.5px;
      font-weight: 600;
    }

    .gp-stat-sub {
      font-size: 12px;
      color: var(--gp-muted);
    }

    /* PANELS */
    .gp-panel {
      padding: 22px 24px;
      display: flex;
      flex-direction: column;
      gap: 18px;
      min-width: 0;
    }

    .gp-panel-head {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 12px;
    }

    .gp-title-with-pill {
      display: flex;
      align-items: center;
      gap: 10px;
    }

    .gp-panel-title {
      font-size: 16px;
      font-weight: 700;
      color: var(--gp-heading);
      line-height: 1.3;
    }

    .gp-panel-sub {
      font-size: 12.5px;
      color: var(--gp-muted);
      margin-top: 3px;
    }

    .gp-view-link {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      font-size: 13px;
      font-weight: 600;
      color: var(--gp-primary);
      text-decoration: none;
      padding: 4px 8px;
      border-radius: 8px;
      white-space: nowrap;
      transition: background var(--gp-transition);
    }

    .gp-view-link:hover {
      background: var(--gp-primary-soft);
    }

    /* 2. MIDDLE GRID */
    .gp-mid-grid {
      display: grid;
      grid-template-columns: 1.6fr 1fr;
      gap: 18px;
      align-items: stretch;
    }

    .gp-growth-summary {
      display: flex;
      align-items: center;
      gap: 18px;
      padding: 12px 16px;
      border-radius: 12px;
      background: var(--gp-surface-subtle);
      border: 1px solid var(--gp-border);
      flex-wrap: wrap;
    }

    .gp-growth-metric {
      display: flex;
      flex-direction: column;
      gap: 2px;
    }

    .gp-growth-k {
      font-size: 11.5px;
      color: var(--gp-muted);
      font-weight: 500;
    }

    .gp-growth-v {
      font-size: 15px;
      font-weight: 700;
      color: var(--gp-heading);
    }

    .gp-growth-v.is-blue {
      color: var(--gp-primary);
    }

    .gp-growth-divider {
      width: 1px;
      height: 28px;
      background: var(--gp-border);
    }

    .gp-line-chart-wrap {
      position: relative;
      display: flex;
      flex-direction: column;
      gap: 8px;
      flex: 1;
      justify-content: flex-end;
    }

    .gp-line-svg {
      width: 100%;
      height: 196px;
      overflow: visible;
    }

    .gp-grid-line {
      stroke: var(--gp-border);
      stroke-width: 1;
      stroke-dasharray: 4 4;
    }

    .gp-grid-baseline {
      stroke: var(--gp-border-strong);
      stroke-width: 1;
    }

    .gp-chart-dot {
      cursor: pointer;
      transition: r 0.15s ease;
    }

    .gp-chart-tooltip {
      position: absolute;
      top: 6px;
      right: 8px;
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 4px 11px;
      border-radius: 999px;
      background: var(--gp-primary-dark);
      color: #ffffff;
      font-size: 12px;
      box-shadow: var(--gp-shadow-sm);
      pointer-events: none;
    }

    .gp-chart-tooltip span {
      color: #b7d2f4;
    }

    .gp-x-labels {
      display: grid;
      gap: 4px;
      padding: 0 8px;
    }

    .gp-x-label-btn {
      background: transparent;
      border: none;
      border-radius: 8px;
      padding: 5px 2px;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 2px;
      cursor: pointer;
      transition: background var(--gp-transition);
    }

    .gp-x-label-btn:hover,
    .gp-x-label-btn.is-active {
      background: var(--gp-primary-soft);
    }

    .gp-x-val {
      font-size: 11.5px;
      font-weight: 700;
      color: var(--gp-heading);
    }

    .gp-x-mo {
      font-size: 11px;
      font-weight: 500;
      color: var(--gp-muted);
    }

    /* TOP TRAINERS */
    .gp-trainer-list {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    .gp-trainer-row {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 11px 13px;
      border-radius: 12px;
      border: 1px solid var(--gp-border);
      background: var(--gp-surface);
      transition: border-color var(--gp-transition), background var(--gp-transition);
    }

    .gp-trainer-row:hover {
      background: var(--gp-primary-softer);
      border-color: var(--gp-primary-border);
    }

    .gp-trainer-avatar {
      width: 40px;
      height: 40px;
      border-radius: 12px;
      background: var(--gp-primary-soft);
      color: var(--gp-primary);
      font-size: 13px;
      font-weight: 700;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }

    .gp-trainer-avatar.is-top {
      background: var(--gp-primary-dark);
      color: #ffffff;
    }

    .gp-trainer-info {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }

    .gp-trainer-name-row {
      display: flex;
      align-items: center;
      gap: 8px;
    }

    .gp-trainer-name {
      font-size: 13.5px;
      font-weight: 600;
      color: var(--gp-heading);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .gp-trainer-exp {
      font-size: 11px;
      font-weight: 600;
      color: var(--gp-primary);
      background: var(--gp-primary-soft);
      padding: 1px 7px;
      border-radius: 999px;
      flex-shrink: 0;
    }

    .gp-trainer-spec {
      font-size: 12px;
      color: var(--gp-muted);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .gp-trainer-bar-track {
      height: 5px;
      background: var(--gp-primary-soft);
      border-radius: 999px;
      overflow: hidden;
      margin-top: 2px;
    }

    .gp-trainer-bar-fill {
      height: 100%;
      background: var(--gp-primary);
      border-radius: 999px;
    }

    .gp-trainer-stats {
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      gap: 2px;
      flex-shrink: 0;
    }

    .gp-trainer-booked {
      font-size: 13px;
      font-weight: 700;
      color: var(--gp-heading);
    }

    .gp-trainer-classes {
      font-size: 11.5px;
      color: var(--gp-muted);
    }

    /* 3. BOTTOM GRID */
    .gp-bot-grid {
      display: grid;
      grid-template-columns: 1fr 1.35fr;
      gap: 18px;
      align-items: stretch;
    }

    .gp-att-chart {
      display: grid;
      grid-template-columns: repeat(7, minmax(0, 1fr));
      gap: 10px;
      align-items: end;
      padding: 8px 4px 2px;
      flex: 1;
    }

    .gp-att-col {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 6px;
    }

    .gp-att-count {
      font-size: 11.5px;
      font-weight: 600;
      color: var(--gp-muted);
    }

    .gp-att-track {
      width: 100%;
      max-width: 38px;
      height: 148px;
      background: var(--gp-primary-soft);
      border-radius: 10px;
      display: flex;
      align-items: flex-end;
      overflow: hidden;
      padding: 3px;
    }

    .gp-att-fill {
      width: 100%;
      background: var(--gp-secondary);
      border-radius: 7px;
      min-height: 6px;
      transition: height 0.35s ease, background var(--gp-transition);
    }

    .gp-att-fill.is-today,
    .gp-att-col:hover .gp-att-fill {
      background: var(--gp-primary);
    }

    .gp-att-day {
      font-size: 12px;
      font-weight: 600;
      color: var(--gp-heading);
    }

    .gp-att-day.is-today {
      color: var(--gp-primary);
      font-weight: 700;
    }

    .gp-att-date {
      font-size: 10.5px;
      color: var(--gp-muted);
      margin-top: -3px;
    }

    .gp-util-box {
      padding: 14px 16px;
      border-radius: 12px;
      background: var(--gp-surface-subtle);
      border: 1px solid var(--gp-border);
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .gp-util-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
    }

    .gp-util-title {
      font-size: 13px;
      font-weight: 600;
      color: var(--gp-heading);
    }

    .gp-util-sub {
      font-size: 11.5px;
      color: var(--gp-muted);
      margin-top: 2px;
    }

    .gp-util-pct {
      font-size: 18px;
      font-weight: 700;
      color: var(--gp-primary);
    }

    /* TODAY'S SCHEDULE */
    .gp-sched-list {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .gp-sched-item {
      display: flex;
      align-items: center;
      gap: 14px;
      padding: 12px 14px;
      border-radius: 12px;
      border: 1px solid var(--gp-border);
      background: var(--gp-surface);
      transition: border-color var(--gp-transition), background var(--gp-transition);
    }

    .gp-sched-item:hover {
      background: var(--gp-primary-softer);
      border-color: var(--gp-primary-border);
    }

    .gp-sched-time {
      min-width: 76px;
      padding: 8px 10px;
      border-radius: 10px;
      background: var(--gp-primary-soft);
      color: var(--gp-primary-dark);
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      line-height: 1.25;
      flex-shrink: 0;
    }

    .gp-sched-start {
      font-size: 13px;
      font-weight: 700;
      color: var(--gp-primary);
    }

    .gp-sched-end {
      font-size: 11px;
      color: var(--gp-muted);
    }

    .gp-sched-day {
      font-size: 10.5px;
      font-weight: 600;
      color: var(--gp-primary-dark);
      margin-top: 2px;
    }

    .gp-sched-main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 5px;
    }

    .gp-sched-title-row {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
    }

    .gp-sched-title {
      font-size: 14px;
      font-weight: 600;
      color: var(--gp-heading);
    }

    .gp-sched-cat {
      font-size: 11px;
      font-weight: 600;
      padding: 1px 8px;
      border-radius: 999px;
      background: var(--gp-surface-subtle);
      border: 1px solid var(--gp-border);
      color: var(--gp-muted);
    }

    .gp-sched-meta {
      display: flex;
      align-items: center;
      gap: 7px;
      font-size: 12px;
      color: var(--gp-muted);
      flex-wrap: wrap;
    }

    .gp-sched-meta-item {
      display: inline-flex;
      align-items: center;
      gap: 4px;
    }

    .gp-sched-meta-item app-gp-icon {
      color: var(--gp-primary);
    }

    .gp-sched-dot {
      color: var(--gp-subtle);
    }

    .gp-sched-cap {
      width: 96px;
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      gap: 5px;
      flex-shrink: 0;
    }

    .gp-sched-cap-top {
      display: flex;
      align-items: baseline;
      gap: 4px;
      font-size: 12px;
      color: var(--gp-muted);
    }

    .gp-sched-cap-top strong {
      font-size: 13px;
      font-weight: 700;
      color: var(--gp-heading);
    }

    .gp-sched-mini-track {
      width: 100%;
      height: 6px;
      border-radius: 999px;
      background: var(--gp-primary-soft);
      overflow: hidden;
    }

    .gp-sched-mini-fill {
      height: 100%;
      border-radius: 999px;
      background: var(--gp-primary);
    }

    @media (max-width: 1180px) {
      .gp-stat-grid {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
      .gp-mid-grid,
      .gp-bot-grid {
        grid-template-columns: 1fr;
      }
    }

    @media (max-width: 640px) {
      .gp-stat-grid {
        grid-template-columns: 1fr;
      }
      .gp-panel {
        padding: 18px 16px;
      }
      .gp-sched-item {
        flex-wrap: wrap;
      }
      .gp-sched-cap {
        width: 100%;
        flex-direction: row;
        align-items: center;
        justify-content: space-between;
      }
      .gp-sched-mini-track {
        max-width: 140px;
      }
    }
  `]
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
  memberships = signal<MembershipDto[]>([]);
  trainers = signal<TrainerDto[]>([]);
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
    const buckets: { key: string; label: string; subLabel: string; count: number }[] = [];
    const indexByKey = new Map<string, number>();

    for (let i = monthsCount - 1; i >= 0; i--) {
      const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
      const y = d.getFullYear();
      const m = d.getMonth() + 1;
      const key = `${y}-${String(m).padStart(2, '0')}`;
      indexByKey.set(key, buckets.length);
      buckets.push({
        key,
        label: this.i18n.t('dashboard.monthShort', { month: m }),
        subLabel: this.i18n.t('dashboard.monthYearFull', { month: m, year: y }),
        count: 0
      });
    }

    for (const ms of this.memberships()) {
      if (ms.status === 'CANCELLED') continue;
      const rawDate = ms.activatedAt || ms.startDate || ms.createdAt;
      if (!rawDate) continue;
      const parsed = new Date(rawDate);
      if (Number.isNaN(parsed.getTime())) continue;
      const key = `${parsed.getFullYear()}-${String(parsed.getMonth() + 1).padStart(2, '0')}`;
      const idx = indexByKey.get(key);
      if (idx !== undefined) {
        buckets[idx].count += 1;
      }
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
  readonly topTrainers = computed<RankedTrainer[]>(() => {
    const trainerList = this.trainers();
    if (!trainerList.length) return [];

    const allKnownSchedules = [...this.todaySchedules(), ...this.upcomingSchedules()];
    const uniqueSchedules = new Map<number, ScheduleDto>();
    for (const s of allKnownSchedules) {
      uniqueSchedules.set(s.id, s);
    }

    const statsByTrainer = new Map<number, { classes: number; booked: number; cap: number }>();
    for (const s of uniqueSchedules.values()) {
      if (!s.trainerId || s.status === 'CANCELLED') continue;
      const cur = statsByTrainer.get(s.trainerId) || { classes: 0, booked: 0, cap: 0 };
      cur.classes += 1;
      cur.booked += s.bookedCount || 0;
      cur.cap += s.capacity || 0;
      statsByTrainer.set(s.trainerId, cur);
    }

    const ranked = trainerList.map((t) => {
      const st = statsByTrainer.get(t.id) || { classes: 0, booked: 0, cap: 0 };
      const util = st.cap > 0 ? Math.min(100, Math.round((st.booked / st.cap) * 100)) : 0;
      return {
        id: t.id,
        fullName: t.fullName,
        initials: this.makeInitials(t.fullName),
        specialty: t.specialties?.length ? t.specialties.slice(0, 2).join(' · ') : this.i18n.t('dashboard.defaultSpecialty'),
        experienceYears: t.experienceYears || 0,
        classCount: st.classes,
        bookedTotal: st.booked,
        utilizationPct: st.cap > 0 ? Math.max(12, util) : Math.min(85, 25 + (t.experienceYears || 1) * 10)
      };
    });

    ranked.sort((a, b) => {
      if (b.bookedTotal !== a.bookedTotal) return b.bookedTotal - a.bookedTotal;
      if (b.classCount !== a.classCount) return b.classCount - a.classCount;
      return b.experienceYears - a.experienceYears;
    });

    return ranked.slice(0, 4);
  });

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
      const key = this.toLocalDateString(d);
      rawBars.push({
        dateKey: key,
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
    const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 0, 0, 0);
    const endOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 23, 59, 59);

    forkJoin({
      dash: this.gymApi.getDashboardStats(),
      memStats: this.gymApi.getMemberStats().pipe(catchError(() => of(null))),
      chkStats: this.gymApi.getCheckInStats(7).pipe(catchError(() => of(null))),
      membershipsPage: this.gymApi
        .getMemberships({ page: 0, size: 100 })
        .pipe(catchError(() => of({ content: [] as MembershipDto[] }))),
      trainersPage: this.gymApi
        .getTrainers({ status: 'ACTIVE', page: 0, size: 20 })
        .pipe(catchError(() => of({ content: [] as TrainerDto[] }))),
      todaySchedPage: this.gymApi
        .getSchedules({
          status: 'SCHEDULED',
          fromTime: this.toLocalIsoDateTime(startOfToday),
          toTime: this.toLocalIsoDateTime(endOfToday),
          page: 0,
          size: 10,
          sortBy: 'startTime',
          sortDir: 'asc'
        })
        .pipe(catchError(() => of({ content: [] as ScheduleDto[] }))),
      upcomingSchedPage: this.gymApi
        .getSchedules({
          status: 'SCHEDULED',
          fromTime: this.toLocalIsoDateTime(now),
          page: 0,
          size: 30,
          sortBy: 'startTime',
          sortDir: 'asc'
        })
        .pipe(catchError(() => of({ content: [] as ScheduleDto[] })))
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.stats.set(res.dash);
          this.memberStats.set(res.memStats);
          this.checkInStats.set(res.chkStats);
          this.memberships.set(res.membershipsPage.content || []);
          this.trainers.set(res.trainersPage.content || []);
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

  private toLocalDateString(d: Date): string {
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }

  private toLocalIsoDateTime(d: Date): string {
    const datePart = this.toLocalDateString(d);
    const hh = String(d.getHours()).padStart(2, '0');
    const mm = String(d.getMinutes()).padStart(2, '0');
    const ss = String(d.getSeconds()).padStart(2, '0');
    return `${datePart}T${hh}:${mm}:${ss}`;
  }

  private makeInitials(fullName: string): string {
    const parts = (fullName || 'PT').trim().split(/\s+/);
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }
}
