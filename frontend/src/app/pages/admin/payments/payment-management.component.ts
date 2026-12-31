import { Component, OnDestroy, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { collectPages, GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  canPayByQr,
  effectiveQrStatus,
  MembershipDto,
  PaymentDto,
  PaymentMethod,
  PaymentStatus
} from '../../../core/models/api.models';
import { Observable, Subscription, finalize, of, switchMap } from 'rxjs';
import { AuthService } from '../../../core/services/auth.service';

type PaymentAction = 'reconcile' | 'closeReview';

@Component({
  selector: 'app-payment-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './payment-management.component.html',
  styleUrl: './payment-management.component.scss'
})
export class PaymentManagementComponent implements OnInit, OnDestroy {
  private readonly gymApi = inject(GymApiService);
  readonly sepay = toSignal(this.gymApi.getSepayStatus());
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);
  private qrPollTimer: ReturnType<typeof setInterval> | null = null;
  private qrPollSub: Subscription | null = null;
  private qrOrderRequest?: Subscription;
  private listRequest?: Subscription;

  readonly auth = inject(AuthService);
  readonly action = signal<{ kind: PaymentAction; payment: PaymentDto } | null>(null);
  detail = '';

  canReconcile(p: PaymentDto): boolean {
    return !!this.sepay()?.reconciliationEnabled && p.method === 'MB_BANK' && p.provider === 'SEPAY' &&
      (p.status === 'FAILED' || p.status === 'EXPIRED' || p.status === 'PENDING');
  }

  canCloseOrder(p: PaymentDto): boolean {
    return !!p.needsReview && p.membershipStatus === 'PENDING' && p.status !== 'REFUND_PENDING'
      && !!p.orderExpiresAt && Date.parse(p.orderExpiresAt) <= Date.now();
  }

  openAction(kind: PaymentAction, payment: PaymentDto): void {
    if (!this.auth.isAdmin() || this.submitting()) return;
    this.resetAction();
    this.action.set({ kind, payment });
  }

  resetAction(): void {
    this.action.set(null);
    this.detail = '';
  }

  submitAction(): void {
    const target = this.action();
    if (!target || !this.auth.isAdmin() || this.submitting()) return;
    const { kind, payment } = target;
    const detail = this.detail.trim();
    if (kind !== 'reconcile' && !detail) return;
    let request: Observable<unknown>;
    switch (kind) {
      case 'reconcile': request = this.gymApi.reconcilePayment(payment.id); break;
      case 'closeReview': request = this.gymApi.closeReviewedOrder(payment.membershipId, detail); break;
    }
    this.submitting.set(true);
    request.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: () => {
        this.resetAction();
        this.toast.success(this.i18n.t('payment.actionDone'));
        this.loadPayments();
      },
      error: err => this.toast.error(this.i18n.t('payment.errorFallback'), err?.error?.message)
    });
  }

  payments = signal<PaymentDto[]>([]);
  pendingMemberships = signal<MembershipDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  methodFilter: PaymentMethod | '' = '';
  statusFilter: PaymentStatus | '' = '';

  qrCreateModalOpen = signal(false);
  activeQrPayment = signal<PaymentDto | null>(null);

  cancelDialogOpen = signal(false);
  cancellingPayment = signal<PaymentDto | null>(null);

  formMembershipId: number | null = null;

  constructor() {
    watchGymChanges(() => {
      if (this.listRequest && !this.listRequest.closed) return false;
      if (this.action() || this.qrCreateModalOpen() || this.activeQrPayment() || this.cancelDialogOpen() || this.submitting()) return false;
      return this.loadPayments(true);
    });
  }

  ngOnInit(): void {
    this.loadPayments();
  }

  ngOnDestroy(): void {
    this.listRequest?.unsubscribe();
    this.qrOrderRequest?.unsubscribe();
    this.stopQrPolling();
  }

  loadPendingMemberships(): void {
    this.pendingMemberships.set([]);
    collectPages(page => this.gymApi.getMemberships({ status: 'PENDING', page, size: 100 })).subscribe({
      next: rows => this.pendingMemberships.set(rows.filter(m => !m.awaitingConfirmation &&
        (!m.orderExpiresAt || Date.parse(m.orderExpiresAt) > Date.now()))),
      error: () => this.toast.error(this.i18n.t('payment.errorFallback'))
    });
  }

  loadPayments(quiet = false): void {
    this.listRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.listRequest = this.gymApi
      .getPaymentHistory({
        keyword: this.keyword.trim() || undefined,
        method: this.methodFilter || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.payments.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('payment.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadPayments();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadPayments();
  }

  openQrCreateModal(): void {
    if (!this.sepay()?.enabled) return;
    this.loadPendingMemberships();
    this.formMembershipId = null;
    this.qrCreateModalOpen.set(true);
  }

  closeModals(): void {
    if (this.submitting()) return;
    this.qrCreateModalOpen.set(false);
  }

  submitQrCreate(): void {
    if (!this.sepay()?.enabled || this.submitting()) return;
    const membershipId = this.formMembershipId;
    if (!membershipId) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.selectPendingOrder'));
      return;
    }
    // The current page may be filtered or missing an order opened by another role.
    this.submitting.set(true);
    this.qrOrderRequest = this.gymApi
      .getPaymentHistory({ membershipId, status: 'PENDING', page: 0, size: 1 })
      .pipe(
        switchMap(({ content }) => {
          const existing = content.find(p => p.membershipId === membershipId && this.canOpenQr(p));
          return existing ? of(existing) : this.gymApi.createQrPayment({ membershipId });
        }),
        finalize(() => this.submitting.set(false))
      )
      .subscribe({
        next: (p) => {
          this.qrCreateModalOpen.set(false);
          this.viewQrPayment(p);
          this.loadPayments();
        },
        error: (err) => this.toast.error(this.i18n.t('payment.toastCreateQrError'), err?.error?.message || this.i18n.t('payment.toastCreateQrError'))
      });
  }

  readonly canOpenQr = canPayByQr;
  readonly effectiveQrStatus = effectiveQrStatus;

  viewQrPayment(p: PaymentDto): void {
    if (!this.sepay()?.enabled || !this.canOpenQr(p)) {
      this.toast.warning(this.i18n.t('payment.toastUnavailableTitle'), this.i18n.t('payment.toastUnavailableMsg'));
      return;
    }
    this.activeQrPayment.set(p);
    this.startQrPolling();
    if (this.sepay()?.mode === 'LIVE' && !p.qrImageUrl) this.refreshQrStatus(false);
  }

  closeQrViewModal(): void {
    this.stopQrPolling();
    this.activeQrPayment.set(null);
  }

  private handlePolledQrPayment(fresh: PaymentDto, manualCheck: boolean): void {
    if (this.activeQrPayment()?.id !== fresh.id) return;
    const statusStr = String(fresh.status);
    if (statusStr === 'SUCCESS' || statusStr === 'PAID') {
      this.closeQrViewModal();
      this.toast.success(
        this.i18n.t('payment.toastWebhookSuccessTitle'),
        this.i18n.t('payment.toastWebhookSuccessMsg')
      );
      this.loadPayments();
      return;
    }

    this.activeQrPayment.set(fresh);
    if (!this.canOpenQr(fresh)) {
      this.stopQrPolling();
      this.loadPayments();
      return;
    }
    if (manualCheck) {
      this.toast.info(
        this.i18n.t('payment.toastNotReceivedTitle'),
        this.i18n.t('payment.toastNotReceivedMsg', { status: this.i18n.paymentStatus(fresh.status, fresh.membershipStatus) })
      );
    }
  }

  private startQrPolling(): void {
    this.stopQrPolling();
    if (!isPlatformBrowser(this.platformId)) return;
    this.qrPollTimer = setInterval(() => {
      const cur = this.activeQrPayment();
      if (!cur || !this.canOpenQr(cur)) {
        this.stopQrPolling();
        if (cur) this.loadPayments();
        return;
      }
      this.refreshQrStatus(false);
    }, 3000);
  }

  private stopQrPolling(): void {
    if (this.qrPollTimer) {
      clearInterval(this.qrPollTimer);
      this.qrPollTimer = null;
    }
    if (this.qrPollSub) {
      this.qrPollSub.unsubscribe();
      this.qrPollSub = null;
    }
  }

  refreshQrStatus(manual = true): void {
    const cur = this.activeQrPayment();
    if (!cur || (this.qrPollSub && !this.qrPollSub.closed)) return;
    this.qrPollSub = this.gymApi.getPaymentById(cur.id).subscribe({
      next: fresh => this.handlePolledQrPayment(fresh, manual),
      error: () => {
        if (manual) this.toast.error(this.i18n.t('payment.errorFallback'));
      }
    });
  }

  askCancel(p: PaymentDto): void {
    this.cancellingPayment.set(p);
    this.cancelDialogOpen.set(true);
  }

  confirmCancel(reason: string): void {
    const target = this.cancellingPayment();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .cancelPayment(target.id, reason || undefined)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.cancelDialogOpen.set(false);
          this.toast.success(this.i18n.t('payment.toastCancelled'));
          this.loadPayments();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.cancelFailed'), err?.error?.message || this.i18n.t('notification.cancelFailed'))
      });
  }

  bankDisplayName(bankCode?: string | null): string {
    if (!bankCode || bankCode.toUpperCase() === 'MBBANK' || bankCode.toUpperCase() === 'MB_BANK' || bankCode === '970422') {
      return this.i18n.t('payment.mbBankDisplay');
    }
    return bankCode;
  }

  statusClass(s: PaymentStatus): string {
    if (s === 'SUCCESS') return 'gp-badge-success';
    if (s === 'PENDING' || s === 'REVIEW_REQUIRED' || s === 'REFUND_PENDING') return 'gp-badge-warning';
    if (s === 'REFUNDED' || s === 'EXPIRED') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }
}
