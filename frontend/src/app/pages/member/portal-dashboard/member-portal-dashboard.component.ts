import { Component, OnDestroy, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { canBookWith, DashboardStatisticsDto } from '../../../core/models/api.models';
import { finalize, Subscription } from 'rxjs';

@Component({
  selector: 'app-member-portal-dashboard',
  standalone: true,
  imports: [CommonModule, RouterLink, TranslatePipe],
  templateUrl: './member-portal-dashboard.component.html',
  styleUrl: './member-portal-dashboard.component.scss'
})
export class MemberPortalDashboardComponent implements OnInit, OnDestroy {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);

  private dashboardRequest?: Subscription;
  loading = signal(true);
  error = signal<string | null>(null);
  stats = signal<DashboardStatisticsDto | null>(null);

  readonly canBookWith = canBookWith;
  daysRemaining = computed(() => {
    const endDate = this.stats()?.member?.activeMembership?.endDate;
    if (!endDate) return null;
    const diff = (Date.parse(endDate) - Date.parse(this.i18n.todayIsoDate())) / 86_400_000;
    return Math.max(0, diff);
  });

  constructor() {
    watchGymChanges(() => {
      if (this.loading()) return false;
      return this.loadData(true);
    });
  }

  ngOnInit(): void {
    this.loadData();
  }

  ngOnDestroy(): void {
    this.dashboardRequest?.unsubscribe();
  }

  loadData(quiet = false): void {
    this.dashboardRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.dashboardRequest = this.gymApi
      .getDashboardStats()
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => this.stats.set(res),
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('dashboard.portal.errorFallback'))
      });
  }
}
