import { I18nService } from '../../../core/services/i18n.service';
import { Component, OnDestroy, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { RouterLink } from '@angular/router';
import { collectPages, GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';
import { CheckInDto, MembershipDto, MyQrDto } from '../../../core/models/api.models';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { forkJoin, finalize, of, Subscription, switchMap } from 'rxjs';

@Component({
  selector: 'app-member-my-qr',
  standalone: true,
  imports: [CommonModule, RouterLink, TranslatePipe],
  templateUrl: './member-my-qr.component.html',
  styleUrl: './member-my-qr.component.scss'
})
export class MemberMyQrComponent implements OnInit, OnDestroy {
  readonly i18n = inject(I18nService);
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);

  private cardRequest?: Subscription;
  loading = signal(true);
  rotating = signal(false);
  error = signal<string | null>(null);
  qrData = signal<MyQrDto | null>(null);
  activeMembership = signal<MembershipDto | null>(null);
  upcomingMembership = signal<MembershipDto | null>(null);
  latestFallbackMembership = signal<MembershipDto | null>(null);
  history = signal<CheckInDto[]>([]);

  constructor() {
    watchGymChanges(() => {
      if (this.loading() || this.rotating()) return false;
      return this.loadAll(true);
    });
  }

  ngOnInit(): void {
    this.loadAll();
  }

  ngOnDestroy(): void {
    this.cardRequest?.unsubscribe();
  }

  loadAll(quiet = false): void {
    if (this.rotating()) return;
    this.cardRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.cardRequest = forkJoin({
      qr: collectPages(page => this.gymApi.getMyMemberships({ page, size: 100 })).pipe(
        switchMap(plans => {
          this.resolveMembershipDisplay(plans);
          return this.activeMembership() ? this.gymApi.getMyQr() : of(null);
        })
      ),
      chk: this.gymApi.getCheckInHistory({ page: 0, size: 10 })
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ qr, chk }) => {
          this.qrData.set(qr);
          this.history.set(chk.content || []);
        },
        error: (err) => {
          this.error.set(err?.error?.message || this.i18n.t('accessCard.aCheckInQRIsAvailableToMembersOn'));
        }
      });
  }

  resolveMembershipDisplay(items: MembershipDto[], today: string = this.i18n.todayIsoDate()): void {
    const validToday = items.filter(
        (m) =>
          m.status === 'ACTIVE' &&
          m.validForUse &&
          (!m.endDate || m.endDate >= today) &&
          (!m.startDate || m.startDate <= today)
      );

    const futureActive =
      items
        .filter((m) => m.status === 'ACTIVE' && !m.validForUse && !!m.startDate && m.startDate > today)
        .sort((a, b) => (a.startDate || '').localeCompare(b.startDate || ''))[0] || null;

    const fallback =
      items.find(m => m.status === 'ACTIVE' && m.frozenUntil && m.frozenUntil >= today) ||
      items.find((m) => m.status === 'PENDING') ||
      items.find(m => !!m.startDate && !!m.endDate && (m.status === 'EXPIRED' || (m.status === 'ACTIVE' && m.endDate < today))) ||
      null;

    this.activeMembership.set(validToday.find(m => !m.ptOnly) ?? validToday[0] ?? null);
    this.upcomingMembership.set(futureActive);
    this.latestFallbackMembership.set(fallback);
  }

  fallbackMembershipMessage(): string {
    const fb = this.latestFallbackMembership();
    if (!fb) {
      return this.i18n.t('accessCard.noActiveMembership');
    }
    if (fb.status === 'ACTIVE' && fb.frozenUntil) {
      return fb.packageName + ' · ' + this.i18n.t('memberPay.frozenUntil') + ' ' + this.i18n.formatDate(fb.frozenUntil);
    }
    if (fb.awaitingConfirmation) return this.i18n.t('memberPay.orderProposal') + ' · ' + fb.packageName;
    if (fb.status === 'PENDING') {
      return this.i18n.t('accessCard.nameIsAwaitingPayment', {name: fb.packageName, date: fb.endDate || ''});
    }
    return this.i18n.t('accessCard.nameExpiredDate', {name: fb.packageName, date: fb.endDate || ''});
  }

  rotateQr(): void {
    if (!this.activeMembership() || this.rotating() || this.loading()) return;
    this.cardRequest?.unsubscribe();
    this.rotating.set(true);
    this.cardRequest = this.gymApi
      .rotateMyQr()
      .pipe(finalize(() => this.rotating.set(false)))
      .subscribe({
        next: (qr) => {
          this.qrData.set(qr);
          this.toast.success(this.i18n.t('accessCard.qRUpdated'), this.i18n.t('accessCard.yourPreviousQRIsNoLongerValid'));
        },
        error: (err) => this.toast.error(this.i18n.t('accessCard.couldNotRenewQR'), err?.error?.message || this.i18n.t('accessCard.pleaseRetry'))
      });
  }

  resolveQrSrc(raw: string | null | undefined): string {
    if (!raw) return '';
    const trimmed = raw.trim();
    return trimmed.startsWith('data:image/') ? trimmed : `data:image/png;base64,${trimmed}`;
  }

  downloadQrPng(): void {
    const qr = this.qrData();
    if (!this.activeMembership() || !qr || !isPlatformBrowser(this.platformId)) return;
    const link = document.createElement('a');
    link.href = this.resolveQrSrc(qr.qrImageBase64);
    link.download = `GymPro-QR-${qr.memberCode}.png`;
    link.click();
  }

  formatDateTime(iso: string): string {
    try {
      return new Date(iso).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' });
    } catch {
      return iso;
    }
  }

  formatTime(iso: string): string {
    try {
      return new Date(iso).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
    } catch {
      return iso;
    }
  }
}
