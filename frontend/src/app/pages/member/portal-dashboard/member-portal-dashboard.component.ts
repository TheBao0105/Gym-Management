import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { DashboardStatisticsDto } from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-member-portal-dashboard',
  standalone: true,
  imports: [CommonModule, RouterLink, TranslatePipe],
  template: `
    <div class="gp-page">
      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'dashboard.portal.loadingTitle' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'dashboard.portal.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadData()">{{ 'common.retry' | t }}</button>
      </div>

      <ng-container *ngIf="!loading() && !error() && stats()?.member as mem">
        <!-- Expiring / No Package Warning Alert -->
        <div class="gp-alert gp-alert-warning" *ngIf="!mem.activeMembership" style="margin-bottom: 18px;">
          <div style="flex:1;">
            <strong>{{ 'dashboard.portal.noPackageStrong' | t }}</strong>
            {{ 'dashboard.portal.noPackageDesc' | t }}
          </div>
          <a routerLink="/portal/payment" class="btn btn-primary btn-sm">{{ 'dashboard.portal.registerNow' | t }}</a>
        </div>

        <div class="gp-alert gp-alert-warning" *ngIf="mem.activeMembership && daysRemaining() !== null && daysRemaining()! <= 7" style="margin-bottom: 18px;">
          <div style="flex:1;">
            <strong>{{ 'dashboard.portal.expiringStrong' | t }}</strong>
            {{ 'dashboard.portal.expiringPrefix' | t: { name: mem.activeMembership.packageName } }}
            <strong class="tabular-nums">{{ daysRemaining() }}</strong>
            {{ 'dashboard.portal.expiringSuffix' | t: { endDate: mem.activeMembership.endDate } }}
          </div>
          <a routerLink="/portal/payment" class="btn btn-primary btn-sm">{{ 'dashboard.portal.renewNow' | t }}</a>
        </div>

        <!-- Dark Hero Greeting Card (#101827) -->
        <section class="gp-hero-card">
          <div class="gp-hero-left">
            <div class="gp-hero-eyebrow">
              <span class="gp-hero-code mono">{{ mem.memberCode }}</span>
              <span class="gp-hero-dot">•</span>
              <span>{{ mem.memberStatus === 'ACTIVE' ? ('dashboard.portal.activeMemberStatus' | t) : mem.memberStatus }}</span>
            </div>
            <h1 class="gp-hero-title">{{ 'dashboard.portal.helloMember' | t: { name: auth.currentUser()?.fullName } }}</h1>
            <p class="gp-hero-sub" *ngIf="mem.activeMembership as pkg">
              {{ 'dashboard.portal.currentPkgPrefix' | t }} <strong>{{ pkg.packageName }}</strong> · {{ 'dashboard.portal.validUntil' | t }}
              <strong class="tabular-nums">{{ pkg.endDate }}</strong>
            </p>
            <p class="gp-hero-sub" *ngIf="!mem.activeMembership">
              {{ 'dashboard.portal.heroReadyPrompt' | t }}
            </p>
          </div>

          <div class="gp-hero-actions">
            <a routerLink="/portal/my-qr" class="btn btn-primary">{{ 'dashboard.portal.openQrBtn' | t }}</a>
            <a routerLink="/portal/booking" class="btn gp-btn-dark-outline">{{ 'dashboard.portal.bookClassBtn' | t }}</a>
          </div>
        </section>

        <!-- KPI Summary -->
        <div class="gp-kpi-grid" style="margin-top: 20px;">
          <div class="gp-card gp-kpi-card">
            <span class="gp-kpi-label">{{ 'dashboard.portal.upcomingClassesLabel' | t }}</span>
            <span class="gp-kpi-value tabular-nums">{{ mem.upcomingBookingsCount }}</span>
            <span class="gp-kpi-meta">{{ 'dashboard.portal.totalBookedMeta' | t: { count: mem.totalBookingsCount } }}</span>
          </div>

          <div class="gp-card gp-kpi-card">
            <span class="gp-kpi-label">{{ 'dashboard.portal.currentMembershipLabel' | t }}</span>
            <span class="gp-kpi-value" style="font-size:1.25rem;">
              {{ mem.activeMembership?.packageName || ('dashboard.portal.notActivated' | t) }}
            </span>
            <span class="gp-kpi-meta tabular-nums" *ngIf="mem.activeMembership">
              {{ 'dashboard.portal.daysLeftMeta' | t: { days: daysRemaining() ?? '—' } }}
            </span>
            <span class="gp-kpi-meta" *ngIf="!mem.activeMembership">{{ 'dashboard.portal.tapToRegisterMeta' | t }}</span>
          </div>

          <div class="gp-card gp-kpi-card">
            <span class="gp-kpi-label">{{ 'dashboard.portal.totalPaidLabel' | t }}</span>
            <span class="gp-kpi-value tabular-nums">{{ mem.totalPaidAmount | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</span>
            <span class="gp-kpi-meta">{{ 'dashboard.portal.confirmedMeta' | t }}</span>
          </div>
        </div>

        <!-- Two Column Details -->
        <div class="gp-portal-two-col">
          <!-- Upcoming Bookings -->
          <div class="gp-card gp-card-pad">
            <div class="gp-card-head">
              <h3>{{ 'dashboard.portal.yourUpcomingClasses' | t }}</h3>
              <a routerLink="/portal/history" class="btn btn-secondary btn-sm">{{ 'common.viewAll' | t }}</a>
            </div>

            <div class="gp-empty-inline" *ngIf="!mem.upcomingBookings.length">
              <p>{{ 'dashboard.portal.noUpcomingClasses' | t }}</p>
              <a routerLink="/portal/booking" class="btn btn-primary btn-sm" style="margin-top:10px;">{{ 'dashboard.portal.findClassBtn' | t }}</a>
            </div>

            <div class="gp-list" *ngIf="mem.upcomingBookings.length">
              <div class="gp-list-item" *ngFor="let b of mem.upcomingBookings">
                <div>
                  <div class="gp-item-title">{{ b.scheduleTitle }}</div>
                  <div class="gp-item-sub">{{ b.roomName }} · {{ 'dashboard.portal.coachPrefix' | t }} {{ b.trainerName || 'GymPro' }}</div>
                </div>
                <div class="gp-item-right tabular-nums">
                  <div>{{ formatDate(b.startTime) }}</div>
                  <div class="gp-item-sub">{{ formatTime(b.startTime) }} – {{ formatTime(b.endTime) }}</div>
                </div>
              </div>
            </div>
          </div>

          <!-- Recent Payments -->
          <div class="gp-card gp-card-pad">
            <div class="gp-card-head">
              <h3>{{ 'dashboard.portal.recentPayments' | t }}</h3>
              <a routerLink="/portal/payment" class="btn btn-secondary btn-sm">{{ 'common.details' | t }}</a>
            </div>

            <div class="gp-empty-inline" *ngIf="!mem.recentPayments.length">
              <p>{{ 'dashboard.portal.noPayments' | t }}</p>
            </div>

            <div class="gp-list" *ngIf="mem.recentPayments.length">
              <div class="gp-list-item" *ngFor="let p of mem.recentPayments">
                <div>
                  <div class="gp-item-title">{{ p.packageName }}</div>
                  <div class="gp-item-sub mono">{{ p.paymentCode }} · {{ p.method }}</div>
                </div>
                <div class="gp-item-right">
                  <strong class="tabular-nums">{{ p.amount | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</strong>
                  <span class="gp-badge" [ngClass]="p.status === 'SUCCESS' ? 'gp-badge-success' : 'gp-badge-warning'">
                    {{ p.status }}
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </ng-container>
    </div>
  `,
  styles: [`
    .gp-hero-card {
      background: #101827;
      color: #ffffff;
      border-radius: 16px;
      padding: 28px 30px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 24px;
      flex-wrap: wrap;
      box-shadow: 0 10px 25px rgba(16, 24, 39, 0.14);
    }
    .gp-hero-eyebrow {
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: 0.8125rem;
      color: #94a3b8;
      margin-bottom: 8px;
    }
    .gp-hero-code {
      padding: 2px 8px;
      border-radius: 999px;
      background: rgba(37, 99, 235, 0.25);
      color: #93c5fd;
      font-weight: 600;
    }
    .gp-hero-title {
      font-size: 1.5rem;
      font-weight: 700;
      color: #ffffff;
      letter-spacing: -0.02em;
    }
    .gp-hero-sub {
      margin-top: 6px;
      font-size: 0.9375rem;
      color: #cbd5e1;
    }
    .gp-hero-actions {
      display: flex;
      gap: 10px;
      flex-wrap: wrap;
    }
    .gp-btn-dark-outline {
      background: rgba(255, 255, 255, 0.08);
      color: #ffffff;
      border: 1px solid rgba(255, 255, 255, 0.2);
    }
    .gp-btn-dark-outline:hover {
      background: rgba(255, 255, 255, 0.16);
    }
    .gp-portal-two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 18px;
    }
    .gp-card-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 14px;
    }
    .gp-card-head h3 {
      font-size: 1rem;
      font-weight: 700;
      color: var(--gp-heading);
    }
    .gp-list { display: flex; flex-direction: column; gap: 10px; }
    .gp-list-item {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      padding: 12px;
      border-radius: 10px;
      border: 1px solid var(--gp-border);
      background: #f8fafc;
    }
    .gp-item-title { font-weight: 600; font-size: 0.875rem; color: var(--gp-heading); }
    .gp-item-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-item-right { text-align: right; display: flex; flex-direction: column; align-items: flex-end; gap: 4px; font-size: 0.85rem; }
    .gp-empty-inline { text-align: center; padding: 20px 0; color: var(--gp-muted); font-size: 0.875rem; }
    @media (max-width: 900px) {
      .gp-portal-two-col { grid-template-columns: 1fr; }
      .gp-hero-card { padding: 22px 20px; }
    }
  `]
})
export class MemberPortalDashboardComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);

  loading = signal(true);
  error = signal<string | null>(null);
  stats = signal<DashboardStatisticsDto | null>(null);

  daysRemaining = computed(() => {
    const endDate = this.stats()?.member?.activeMembership?.endDate;
    if (!endDate) return null;
    const end = new Date(endDate);
    const diff = Math.ceil((end.getTime() - Date.now()) / (1000 * 60 * 60 * 24));
    return Math.max(0, diff);
  });

  ngOnInit(): void {
    this.loadData();
  }

  loadData(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getDashboardStats()
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => this.stats.set(res),
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('dashboard.portal.errorFallback'))
      });
  }

  formatDate(iso: string): string {
    return this.i18n.formatDate(iso);
  }

  formatTime(iso: string): string {
    return this.i18n.formatTime(iso);
  }
}
