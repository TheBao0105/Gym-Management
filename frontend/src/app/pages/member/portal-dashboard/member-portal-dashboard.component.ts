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
  templateUrl: './member-portal-dashboard.component.html',
  styleUrl: './member-portal-dashboard.component.scss'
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
