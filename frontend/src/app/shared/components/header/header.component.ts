import { Component, inject, output, signal, computed, DestroyRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, NavigationEnd, RouterLink } from '@angular/router';
import { catchError, EMPTY, filter, fromEvent, startWith, Subscription, switchMap, takeUntil } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { GymApiService, InboxNotice, AuditEntry, watchGymChanges } from '../../../core/services/gym-api.service';
import { ApiService } from '../../../core/services/api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { GpIconComponent } from '../icon/gp-icon.component';
import { ChatbotWidgetComponent } from '../chatbot/chatbot-widget.component';
import { LangSwitcherComponent } from '../lang-switcher/lang-switcher.component';
import { TranslatePipe } from '../../pipes/translate.pipe';

const ROUTE_TITLE_KEYS: Record<string, { titleKey: string; subtitleKey?: string }> = {
  '/admin/pt': { titleKey: 'navigation.payroll' },
  '/trainer/dashboard': { titleKey: 'navigation.teaching' },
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
  '/admin/profile': { titleKey: 'user.tabSecurity' },
  '/admin/accounts': { titleKey: 'header.routes.adminAccountsTitle', subtitleKey: 'header.routes.adminAccountsSub' },
  '/portal/dashboard': { titleKey: 'header.routes.portalDashboardTitle' },
  '/portal/payment': { titleKey: 'header.routes.portalPaymentTitle', subtitleKey: 'header.routes.portalPaymentSub' },
  '/portal/booking': { titleKey: 'header.routes.portalBookingTitle', subtitleKey: 'header.routes.portalBookingSub' },
  '/portal/history': { titleKey: 'header.routes.portalHistoryTitle', subtitleKey: 'header.routes.portalHistorySub' },
  '/portal/workout-history': { titleKey: 'workoutHistory.title' },
  '/portal/my-qr': { titleKey: 'header.routes.portalMyQrTitle', subtitleKey: 'header.routes.portalMyQrSub' },
  '/portal/profile': { titleKey: 'header.routes.portalProfileTitle', subtitleKey: 'header.routes.portalProfileSub' },
  '/ai-coach': { titleKey: 'header.routes.aiCoachTitle', subtitleKey: 'header.routes.aiCoachSub' }
};

@Component({
  selector: 'app-header',
  standalone: true,
  imports: [CommonModule, RouterLink, GpIconComponent, LangSwitcherComponent, ChatbotWidgetComponent, TranslatePipe],
  templateUrl: './header.component.html',
  styleUrl: './header.component.scss'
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

  private readonly gym = inject(GymApiService);
  readonly panel = signal<'notices' | 'audit' | null>(null);
  readonly notices = signal<InboxNotice[]>([]);
  readonly moreAudit = signal(false);
  readonly history = signal<AuditEntry[]>([]);
  readonly badge = computed(() => this.notices().filter(item => item.unread).length);
  readonly inboxError = signal(false);

  private inboxRequest?: Subscription;
  private userRequest?: Subscription;

  loadNotices(): void {
    this.inboxRequest?.unsubscribe();
    this.inboxRequest = this.gym.inbox().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: items => { this.notices.set(items); this.inboxError.set(false); },
      error: () => this.inboxError.set(true)
    });
  }

  read(): void {
    const last = this.notices()[0]?.id;
    if (last) this.gym.markRead(last).subscribe(() => this.loadNotices());
  }

  showHistory(before?: number): void {
    this.panel.set('audit');
    this.gym.audit(before).pipe(takeUntilDestroyed(this.destroyRef)).subscribe(rows => {
      this.moreAudit.set(rows.length === 50);
      this.history.set(before ? [...this.history(), ...rows] : rows);
    });
  }

  constructor() {
    this.loadNotices();
    watchGymChanges(() => {
      this.loadNotices();
      this.userRequest?.unsubscribe();
      this.userRequest = this.auth.fetchMe().pipe(
        catchError(() => EMPTY),
        takeUntilDestroyed(this.destroyRef)
      ).subscribe();
    }, false);
    const api = inject(ApiService);
    fromEvent<PageTransitionEvent>(window, 'pageshow').pipe(
      filter(event => event.persisted),
      startWith(null),
      switchMap(() => api.changes().pipe(takeUntil(fromEvent(window, 'pagehide')))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(() => {
      if (!document.hidden) {
        window.dispatchEvent(new Event('gym-change'));
      }
    });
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
    if (role === 'TRAINER') return this.i18n.t('common.roles.TRAINER');
    return this.i18n.t('common.roles.MEMBER');
  }
}
