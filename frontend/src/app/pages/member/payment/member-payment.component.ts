import { I18nService } from '../../../core/services/i18n.service';
import { Component, DestroyRef, OnDestroy, OnInit, PLATFORM_ID, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { collectPages, GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { ToastService } from '../../../core/services/toast.service';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import {
  canBookWith,
  canPayByQr,
  effectiveQrStatus,
  MembershipDto,
  PACKAGE_CATALOG,
  PackageDto,
  PaymentDto,
  PaymentStatus,
  qrDeadline
} from '../../../core/models/api.models';
import { Subscription, forkJoin, finalize, timer } from 'rxjs';

@Component({
  selector: 'app-member-payment',
  host: { '(window:focus)': 'refreshOnReturn()' },
  standalone: true,
  imports: [CommonModule, RouterLink, ConfirmDialogComponent],
  templateUrl: './member-payment.component.html',
  styleUrl: './member-payment.component.scss'
})
export class MemberPaymentComponent implements OnInit, OnDestroy {
  readonly i18n = inject(I18nService);
  private readonly gymApi = inject(GymApiService);
  readonly sepay = toSignal(this.gymApi.getSepayStatus());
  private readonly historySize = 20;
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);
  private readonly destroyRef = inject(DestroyRef);

  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);
  creatingQr = signal(false);

  packages = signal<PackageDto[]>([]);
  readonly awaitingReview = computed(() => {
    const pending = this.pendingMembership();
    return !!pending && this.payments().some(p => p.membershipId === pending.id &&
      (p.needsReview || p.status === 'REVIEW_REQUIRED' || p.status === 'REFUND_PENDING'));
  });
  private readonly query = inject(ActivatedRoute, { optional: true })?.snapshot.queryParamMap;
  ptOnly = signal(this.query?.get('type') === 'pt');
  selectedPlanId = signal(Number(this.query?.get('packageId')) || null);
  readonly compatibleTiers = signal(this.query?.get('tiers')?.split(',') ?? null);
  private readonly compatiblePackageIds = this.query?.get('packageIds')?.split(',').map(Number);
  private readonly sessionType = this.query?.get('kind');
  ptPasses = signal<MembershipDto[]>([]);
  visiblePackages = computed(() => this.packages().filter(p => {
    if (this.selectedPlanId()) return p.id === this.selectedPlanId();
    if (this.ptOnly() && !p.ptSessionsIncluded) return false;
    const tiers = this.compatibleTiers();
    if (!tiers) return true;
    if (this.sessionType === 'pt' && this.compatiblePackageIds && !this.compatiblePackageIds.includes(p.id)) return false;
    return tiers.includes(p.category ?? 'BASIC') &&
      (this.sessionType === 'pt' ? p.ptSessionsIncluded > 0 : !!p.groupClasses);
  }));
  readonly canBookWith = canBookWith;
  private readonly confirmedPaymentId = signal<number | null>(null);
  readonly purchasedPass = computed(() => {
    const payment = this.payments().find(p => p.id === this.confirmedPaymentId());
    if (!payment || payment.needsReview || payment.status !== 'SUCCESS') return null;
    return this.memberships().find(m => m.id === payment.membershipId && m.status === 'ACTIVE' && m.validForUse) ?? null;
  });
  memberships = signal<MembershipDto[]>([]);
  payments = signal<PaymentDto[]>([]);

  activeMembership = signal<MembershipDto | null>(null);
  upcomingMembership = signal<MembershipDto | null>(null);
  readonly displayedGymPass = computed(() => this.activeMembership() ?? this.upcomingMembership());
  pendingMembership = signal<MembershipDto | null>(null);
  readonly hasUnexpiredPass = computed(() => {
    const today = this.i18n.todayIsoDate();
    return this.memberships().some(m => m.status === 'ACTIVE' &&
      (m.validForUse || (m.endDate && m.endDate >= today) || (m.startDate && m.startDate > today)));
  });
  readonly canCollapseCatalog = computed(() => this.hasUnexpiredPass() || !!this.pendingMembership());
  readonly catalogOpen = signal(!!this.selectedPlanId() || !!this.compatibleTiers() || this.ptOnly());
  readonly paymentBlocked = computed(() => this.hasUnexpiredPass() || !!this.pendingMembership()?.upgradeCredit);
  readonly review = signal<PackageDto | null>(null);
  readonly cancelTarget = signal<MembershipDto | null>(null);
  readonly purchaseMessage = computed(() => {
    const plan = this.review();
    if (!plan) return '';
    return this.i18n.t('memberPay.purchaseDetails', {
      name: plan.name, days: plan.durationDays, sessions: plan.ptSessionsIncluded || 0,
      amount: this.i18n.formatCurrencyVnd(plan.price)
    });
  });

  readonly cancelling = signal<MembershipDto | null>(null);
  activeQrPayment = signal<PaymentDto | null>(null);
  remainingSeconds = signal<number>(0);

  readonly trackedQr = signal<PaymentDto | null>(null);
  private pollTimer?: Subscription;
  private pollSub?: Subscription;
  private manualCheckQueued = false;
  private loadSub?: Subscription;

  constructor() {
    watchGymChanges(() => {
      if (this.loading() || this.activeQrPayment() || this.trackedQr() || this.submitting() || this.creatingQr() ||
          this.review() || this.cancelTarget() || this.cancelling()) return false;
      return this.loadAll(true);
    }, false);
  }

  ngOnInit(): void {
    this.loadAll();
  }

  ngOnDestroy(): void {
    this.loadSub?.unsubscribe();
    this.stopPolling();
  }

  refreshOnReturn(): void {
    if (this.trackedQr()) this.checkQrNow();
    else if (!this.loading() && !this.creatingQr() && !this.activeQrPayment()) this.loadAll(true);
  }

  loadAll(quiet = false): void {
    this.loadSub?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.loadSub = forkJoin({
      pkgs: collectPages(page => this.gymApi.getPackages({ status: 'ACTIVE', page, size: 100 })),
      ms: collectPages(page => this.gymApi.getMyMemberships({ page, size: 100 })),
      pay: this.gymApi.getPaymentHistory({ page: 0, size: this.historySize })
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ pkgs, ms: list, pay }) => {
          this.packages.set(pkgs.sort((a, b) =>
            PACKAGE_CATALOG.indexOf(a.category ?? 'SELF') - PACKAGE_CATALOG.indexOf(b.category ?? 'SELF')
            || a.durationDays - b.durationDays || a.price - b.price
          ));
          const today = this.i18n.todayIsoDate();
          this.memberships.set(list);
          this.ptPasses.set(list.filter(m => m.status === 'ACTIVE' && m.validForUse && m.ptSessionsIncluded));
          const gymPasses = list.filter(m => !m.ptOnly && m.status === 'ACTIVE');
          this.activeMembership.set(gymPasses.find(m => m.validForUse) ?? null);
          this.upcomingMembership.set(gymPasses
            .filter(m => !m.validForUse && m.startDate && m.startDate > today)
            .sort((a, b) => a.startDate!.localeCompare(b.startDate!))[0] ?? null);
          this.pendingMembership.set(list.find((m) => m.status === 'PENDING') || null);
          if (this.paymentBlocked()) this.activeQrPayment.set(null);
          this.payments.set(pay.content || []);
          const pending = this.payments().find(p => this.canOpenQr(p));
          if (pending) this.startPolling(pending);
          else this.stopPolling();
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('memberPay.unableToLoadPackages'))
      });
  }

  packageKey(_index: number, plan: PackageDto): number { return plan.id; }

  readonly plansById = computed(() => new Map(this.packages().map(plan => [plan.id, plan])));

  coachParams(plan: PackageDto, coach: { id: number; name: string }, membershipId?: number) {
    const filters = membershipId ? { membershipId, type: 'pt', available: true } : this.scheduleParams(plan, 'pt');
    return { ...filters, trainerId: coach.id, trainerName: coach.name };
  }

  scheduleParams(plan: PackageDto, type: 'pt' | 'group') {
    const owned = this.memberships().filter(m => m.packageId === plan.id && m.status === 'ACTIVE'
      && (m.validForUse || (m.startDate && m.startDate > this.i18n.todayIsoDate())));
    // A spent pass stays in booking mode so the catalog cannot show it as bookable again.
    const pass = owned.find(m => m.validForUse && (type === 'pt' ? (m.ptSessionsRemaining ?? 0) > 0 : m.groupClasses))
      ?? owned[0];
    return pass
      ? { membershipId: pass.id, type, available: true }
      : { type, available: true, tier: plan.category, packageId: plan.id };
  }

  confirmPurchase(): void {
    const plan = this.review();
    if (!this.sepay()?.enabled || !plan || this.submitting()) return;
    this.review.set(null);
    if (this.hasUnexpiredPass() || this.pendingMembership()) return;
    this.submitOrder(this.gymApi.createMembership({ packageId: plan.id, expectedPrice: plan.price }));
  }

  acceptOrder(ms: MembershipDto): void {
    if (!this.sepay()?.enabled || this.paymentBlocked() || !ms.awaitingConfirmation || this.submitting() || this.awaitingReview()) return;
    this.submitOrder(this.gymApi.confirmMembership(ms.id));
  }

  private submitOrder(request: ReturnType<GymApiService['createMembership']>): void {
    this.submitting.set(true);
    request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.submitting.set(false)))
      .subscribe({
        next: order => {
          this.pendingMembership.set(order);
          if (!order.awaitingConfirmation) this.payMembershipQr(order);
        },
        error: err => this.orderError(err)
      });
  }

  requestCancellation(reason: string): void {
    const pass = this.cancelTarget();
    if (!pass || !reason.trim() || this.submitting()) return;
    this.submitting.set(true);
    this.gymApi.requestCancellation(pass.id, reason.trim())
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.cancelTarget.set(null);
          this.toast.success(this.i18n.t('memberPay.cancelWaiting'));
          this.loadAll();
        },
        error: err => {
          this.cancelTarget.set(null);
          this.orderError(err);
        }
      });
  }

  cancelOrder(): void {
    const order = this.cancelling();
    if (!order || this.submitting() || this.awaitingReview()) return;
    this.submitting.set(true);
    this.gymApi.cancelMembership(order.id, this.i18n.t(order.awaitingConfirmation ? 'memberPay.reject' : 'memberPay.cancelOrder'))
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.stopPolling();
          this.activeQrPayment.set(null);
          this.pendingMembership.set(null);
          this.cancelling.set(null);
          this.toast.success(this.i18n.t('memberPay.orderCancelled'));
          this.loadAll();
        },
        error: err => this.orderError(err)
      });
  }

  private orderError(err: { error?: { message?: string } }): void {
    this.cancelling.set(null);
    this.toast.error(err.error?.message || this.i18n.t('memberPay.orderFailed'));
    this.loadAll();
  }

  payMembershipQr(ms: MembershipDto): void {
    if (!this.sepay()?.enabled || this.paymentBlocked() || ms.awaitingConfirmation || this.creatingQr() || this.awaitingReview()) return;
    const existingValidQr = this.payments().find(
      (p) => p.membershipId === ms.id && this.canOpenQr(p)
    );
    if (existingValidQr) {
      this.openQrModal(existingValidQr);
      return;
    }

    this.creatingQr.set(true);
    this.gymApi
      .createQrPayment({ membershipId: ms.id })
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.creatingQr.set(false)))
      .subscribe({
        next: (pay) => {
          this.loadSub?.unsubscribe();
          this.payments.update(history => [pay, ...history.filter(p => p.id !== pay.id)].slice(0, this.historySize));
          this.openQrModal(pay);
        },
        error: (err) => {
          this.toast.error(this.i18n.t('memberPay.cannotGenerateVietQR'), err?.error?.message || this.i18n.t('memberPay.tryLater'));
          this.loadAll();
        }
      });
  }

  readonly effectiveQrStatus = effectiveQrStatus;

  canOpenQr(pay: PaymentDto): boolean {
    return !this.paymentBlocked() && !this.awaitingReview() && canPayByQr(pay);
  }

  openQrModal(pay: PaymentDto): void {
    if (!this.sepay()?.enabled || !this.canOpenQr(pay)) {
      this.toast.warning(this.i18n.t('memberPay.transactionUnavailable'), this.i18n.t('memberPay.onlyPendingPaymentsWithValidQRCo'));
      return;
    }
    this.activeQrPayment.set(pay);
    this.syncRemainingSeconds(pay);
    this.startPolling(pay);
    if (this.sepay()?.mode === 'LIVE' && !pay.qrImageUrl) this.checkQrNow();
  }

  closeQrModal(): void {
    // The member may close the QR to switch to their banking app.
    this.activeQrPayment.set(null);
  }

  checkQrNow(manual = false): void {
    const payment = this.trackedQr();
    if (!payment) return;
    if (this.pollSub && !this.pollSub.closed) {
      if (manual) this.manualCheckQueued = true;
      return;
    }
    this.pollSub = this.gymApi.getPaymentById(payment.id).pipe(
      finalize(() => {
        if (!this.manualCheckQueued || this.trackedQr()?.id !== payment.id) return;
        this.manualCheckQueued = false;
        this.checkQrNow(true);
      })
    ).subscribe({
      next: fresh => {
        if (fresh.id !== payment.id) return;
        if (this.activeQrPayment()?.id === fresh.id) this.activeQrPayment.set(fresh);
        if (this.canOpenQr(fresh)) {
          this.trackedQr.set(fresh);
          if (manual) this.toast.info(this.i18n.t('memberPay.paymentHasNotArrived'), this.i18n.t('memberPay.weWillContinueChecking'));
          return;
        }

        this.stopPolling();
        if (fresh.status === 'SUCCESS' && !fresh.needsReview) {
          this.confirmedPaymentId.set(fresh.id);
          this.closeQrModal();
          this.toast.success(this.i18n.t('memberPay.paymentSuccessfulText'), this.i18n.t('memberPay.yourPaymentWasRecorded'));
        }
        this.loadAll();
      },
      error: err => {
        if (manual) this.toast.error(this.i18n.t('memberPay.unableToCheckTransaction'), err?.error?.message || this.i18n.t('memberPay.pleaseRetry'));
        if (effectiveQrStatus(payment) === 'EXPIRED') {
          this.stopPolling();
          this.loadAll();
        }
      }
    });
  }

  private startPolling(payment: PaymentDto): void {
    if (!isPlatformBrowser(this.platformId) || this.trackedQr()?.id === payment.id) return;
    this.stopPolling();
    this.trackedQr.set(payment);
    this.pollTimer = timer(0, 1000).subscribe(tick => {
      const current = this.trackedQr();
      if (!current) return;
      if (this.activeQrPayment()) this.syncRemainingSeconds(current);
      if (tick % 3 === 0 || effectiveQrStatus(current) === 'EXPIRED') this.checkQrNow();
    });
  }

  private syncRemainingSeconds(pay: PaymentDto | null): void {
    if (!pay || !pay.expiresAt) {
      this.remainingSeconds.set(0);
      return;
    }
    const diffSec = Math.max(0, Math.floor((qrDeadline(pay) - Date.now()) / 1000));
    this.remainingSeconds.set(diffSec);
  }

  remainingTimeText(): string {
    const total = this.remainingSeconds();
    const mins = Math.floor(total / 60);
    const secs = total % 60;
    return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }

  private stopPolling(): void {
    this.manualCheckQueued = false;
    this.pollTimer?.unsubscribe();
    this.pollSub?.unsubscribe();
    this.trackedQr.set(null);
  }

  bankDisplayName(bankCode?: string | null): string {
    if (!bankCode || bankCode.toUpperCase() === 'MBBANK' || bankCode.toUpperCase() === 'MB_BANK' || bankCode === '970422') {
      return 'MB Bank (BIN 970422)';
    }
    return bankCode;
  }

  statusClass(s: PaymentStatus): string {
    if (s === 'SUCCESS') return 'gp-badge-success';
    if (s === 'PENDING' || s === 'REVIEW_REQUIRED' || s === 'REFUND_PENDING') return 'gp-badge-warning';
    if (s === 'EXPIRED' || s === 'REFUNDED') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }

  formatDateTime(iso: string): string {
    try {
      return new Date(iso).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' });
    } catch {
      return iso;
    }
  }
}
