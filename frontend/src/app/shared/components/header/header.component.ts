import { Component, inject, output, signal, computed, DestroyRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, NavigationEnd, RouterLink } from '@angular/router';
import { filter } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { GpIconComponent } from '../icon/gp-icon.component';
import { LangSwitcherComponent } from '../lang-switcher/lang-switcher.component';
import { TranslatePipe } from '../../pipes/translate.pipe';

const ROUTE_TITLE_KEYS: Record<string, { titleKey: string; subtitleKey?: string }> = {
  '/admin/dashboard': { titleKey: 'header.routes.adminDashboardTitle' },
  '/admin/qr-checkin': { titleKey: 'header.routes.adminQrCheckinTitle', subtitleKey: 'header.routes.adminQrCheckinSub' },
  '/admin/bookings': { titleKey: 'header.routes.adminBookingsTitle', subtitleKey: 'header.routes.adminBookingsSub' },
  '/admin/schedule': { titleKey: 'header.routes.adminScheduleTitle', subtitleKey: 'header.routes.adminScheduleSub' },
  '/admin/payments': { titleKey: 'header.routes.adminPaymentsTitle', subtitleKey: 'header.routes.adminPaymentsSub' },
  '/admin/members': { titleKey: 'header.routes.adminMembersTitle', subtitleKey: 'header.routes.adminMembersSub' },
  '/admin/memberships': { titleKey: 'header.routes.adminMembershipsTitle', subtitleKey: 'header.routes.adminMembershipsSub' },
  '/admin/packages': { titleKey: 'header.routes.adminPackagesTitle', subtitleKey: 'header.routes.adminPackagesSub' },
  '/admin/trainers': { titleKey: 'header.routes.adminTrainersTitle', subtitleKey: 'header.routes.adminTrainersSub' },
  '/admin/rooms': { titleKey: 'header.routes.adminRoomsTitle', subtitleKey: 'header.routes.adminRoomsSub' },
  '/admin/reports': { titleKey: 'header.routes.adminReportsTitle', subtitleKey: 'header.routes.adminReportsSub' },
  '/admin/staff': { titleKey: 'header.routes.adminStaffTitle', subtitleKey: 'header.routes.adminStaffSub' },
  '/admin/accounts': { titleKey: 'header.routes.adminAccountsTitle', subtitleKey: 'header.routes.adminAccountsSub' },
  '/portal/dashboard': { titleKey: 'header.routes.portalDashboardTitle' },
  '/portal/payment': { titleKey: 'header.routes.portalPaymentTitle', subtitleKey: 'header.routes.portalPaymentSub' },
  '/portal/booking': { titleKey: 'header.routes.portalBookingTitle', subtitleKey: 'header.routes.portalBookingSub' },
  '/portal/history': { titleKey: 'header.routes.portalHistoryTitle', subtitleKey: 'header.routes.portalHistorySub' },
  '/portal/my-qr': { titleKey: 'header.routes.portalMyQrTitle', subtitleKey: 'header.routes.portalMyQrSub' },
  '/portal/profile': { titleKey: 'header.routes.portalProfileTitle', subtitleKey: 'header.routes.portalProfileSub' },
  '/ai-coach': { titleKey: 'header.routes.aiCoachTitle', subtitleKey: 'header.routes.aiCoachSub' }
};

@Component({
  selector: 'app-header',
  standalone: true,
  imports: [CommonModule, RouterLink, GpIconComponent, LangSwitcherComponent, TranslatePipe],
  template: `
    <header class="gp-header">
      <div class="gp-header-left">
        <button
          type="button"
          class="gp-menu-trigger"
          (click)="toggleSidebar.emit()"
          [attr.aria-label]="'header.openMenu' | t"
        >
          <app-gp-icon name="menu" [size]="19"></app-gp-icon>
        </button>

        <div class="gp-header-titles">
          <h2 class="gp-header-title">{{ pageTitleKey() | t }}</h2>
          <p class="gp-header-subtitle">
            <ng-container *ngIf="customSubtitleKey() as subKey; else greetingTpl">
              {{ subKey | t }}
            </ng-container>
            <ng-template #greetingTpl>
              {{ 'header.greetingPrefix' | t }} <strong>{{ greetingName() }}</strong> · {{ 'header.greetingSuffix' | t }}
            </ng-template>
          </p>
        </div>
      </div>

      <div class="gp-header-right">
        <app-lang-switcher></app-lang-switcher>

        <div class="gp-date-pill" [attr.title]="'header.currentDate' | t">
          <app-gp-icon name="calendar" [size]="15"></app-gp-icon>
          <span>{{ formattedToday() }}</span>
        </div>

        <a
          *ngIf="!auth.isMember()"
          routerLink="/admin/qr-checkin"
          class="btn btn-outline btn-sm gp-quick-checkin"
        >
          <app-gp-icon name="qr" [size]="15"></app-gp-icon>
          <span>{{ 'header.quickCheckin' | t }}</span>
        </a>

        <a
          [routerLink]="auth.isMember() ? '/portal/profile' : (auth.isAdmin() ? '/admin/accounts' : '/admin/dashboard')"
          class="gp-header-user"
        >
          <span class="gp-header-avatar">{{ initials() }}</span>
          <span class="gp-header-user-info">
            <span class="gp-header-name">{{ auth.currentUser()?.fullName }}</span>
            <span class="gp-header-role">{{ roleText() }}</span>
          </span>
        </a>
      </div>
    </header>
  `,
  styles: [`
    .gp-header {
      height: 72px;
      background: var(--gp-surface);
      border-bottom: 1px solid var(--gp-border);
      padding: 0 28px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 16px;
      position: sticky;
      top: 0;
      z-index: 30;
    }

    .gp-header-left {
      display: flex;
      align-items: center;
      gap: 14px;
      min-width: 0;
    }

    .gp-menu-trigger {
      display: none;
      width: 38px;
      height: 38px;
      border-radius: 10px;
      border: 1px solid var(--gp-border);
      background: var(--gp-surface);
      color: var(--gp-heading);
      cursor: pointer;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
      transition: all var(--gp-transition);
    }
    .gp-menu-trigger:hover {
      background: var(--gp-primary-soft);
      color: var(--gp-primary);
      border-color: var(--gp-primary-border);
    }

    .gp-header-titles {
      min-width: 0;
    }

    .gp-header-title {
      font-size: 19px;
      font-weight: 700;
      color: var(--gp-heading);
      line-height: 1.2;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .gp-header-subtitle {
      font-size: 13px;
      color: var(--gp-muted);
      margin-top: 2px;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .gp-header-subtitle strong {
      color: var(--gp-heading);
      font-weight: 600;
    }

    .gp-header-right {
      display: flex;
      align-items: center;
      gap: 12px;
      flex-shrink: 0;
    }

    .gp-date-pill {
      display: inline-flex;
      align-items: center;
      gap: 7px;
      height: 36px;
      padding: 0 13px;
      border-radius: 10px;
      background: var(--gp-surface-subtle);
      border: 1px solid var(--gp-border);
      color: var(--gp-muted);
      font-size: 12.5px;
      font-weight: 500;
      white-space: nowrap;
    }

    .gp-date-pill app-gp-icon {
      color: var(--gp-primary);
    }

    .gp-header-user {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 4px 12px 4px 5px;
      border-radius: 999px;
      border: 1px solid var(--gp-border);
      background: var(--gp-surface);
      text-decoration: none;
      color: inherit;
      transition: all var(--gp-transition);
    }

    .gp-header-user:hover {
      background: var(--gp-primary-softer);
      border-color: var(--gp-primary-border);
    }

    .gp-header-avatar {
      width: 32px;
      height: 32px;
      border-radius: 50%;
      background: var(--gp-primary);
      color: #ffffff;
      font-size: 12px;
      font-weight: 700;
      display: inline-flex;
      align-items: center;
      justify-content: center;
    }

    .gp-header-user-info {
      display: flex;
      flex-direction: column;
      line-height: 1.2;
    }

    .gp-header-name {
      font-size: 13px;
      font-weight: 600;
      color: var(--gp-heading);
    }

    .gp-header-role {
      font-size: 11px;
      color: var(--gp-muted);
    }

    @media (max-width: 1024px) {
      .gp-menu-trigger {
        display: inline-flex;
      }
      .gp-header {
        padding: 0 18px;
        height: 64px;
      }
    }

    @media (max-width: 768px) {
      .gp-date-pill,
      .gp-quick-checkin {
        display: none;
      }
    }

    @media (max-width: 560px) {
      .gp-header-subtitle,
      .gp-header-user-info {
        display: none;
      }
      .gp-header-user {
        padding: 4px;
      }
    }
  `]
})
export class HeaderComponent {
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  toggleSidebar = output<void>();

  pageTitleKey = signal('header.routes.adminDashboardTitle');
  customSubtitleKey = signal<string | null>(null);

  readonly formattedToday = computed(() =>
    new Intl.DateTimeFormat(this.i18n.locale(), {
      weekday: 'short',
      day: '2-digit',
      month: 'short',
      year: 'numeric'
    }).format(new Date())
  );

  readonly greetingName = computed(() => {
    return this.auth.currentUser()?.fullName || this.i18n.t('header.greetingFallbackName');
  });

  constructor() {
    this.updateTitle(this.router.url);
    this.router.events
      .pipe(
        filter((e): e is NavigationEnd => e instanceof NavigationEnd),
        takeUntilDestroyed(this.destroyRef)
      )
      .subscribe((e) => this.updateTitle(e.urlAfterRedirects));
  }

  private updateTitle(url: string): void {
    const cleanUrl = url.split('?')[0];
    const match = ROUTE_TITLE_KEYS[cleanUrl];
    if (match) {
      this.pageTitleKey.set(match.titleKey);
      this.customSubtitleKey.set(match.subtitleKey || null);
    } else {
      this.pageTitleKey.set('header.routes.adminDashboardTitle');
      this.customSubtitleKey.set(null);
    }
  }

  initials(): string {
    const name = this.auth.currentUser()?.fullName || 'GP';
    const parts = name.trim().split(/\s+/);
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }

  roleText(): string {
    const role = this.auth.userRole();
    if (role === 'ADMIN') return this.i18n.t('common.roles.ADMIN');
    if (role === 'EMPLOYEE') return this.i18n.t('common.roles.EMPLOYEE');
    return this.i18n.t('common.roles.MEMBER');
  }
}
