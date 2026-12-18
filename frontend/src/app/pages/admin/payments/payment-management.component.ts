import { Component, OnDestroy, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  MembershipDto,
  PaymentDto,
  PaymentMethod,
  PaymentStatus
} from '../../../core/models/api.models';
import { Subscription, finalize } from 'rxjs';

@Component({
  selector: 'app-payment-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './payment-management.component.html',
  styleUrl: './payment-management.component.scss'
})
export class PaymentManagementComponent implements OnInit, OnDestroy {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);
  private qrPollTimer: ReturnType<typeof setInterval> | null = null;
  private qrPollSub: Subscription | null = null;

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

  directModalOpen = signal(false);
  qrCreateModalOpen = signal(false);
  activeQrPayment = signal<PaymentDto | null>(null);
  refundModalOpen = signal(false);
  refundTarget = signal<PaymentDto | null>(null);

  cancelDialogOpen = signal(false);
  cancellingPayment = signal<PaymentDto | null>(null);

  formMembershipId: number | null = null;
  directMethod: 'CASH' | 'BANK_TRANSFER' = 'CASH';
  bankRef = '';
  confirmedImmediately = true;
  directNotes = '';

  refundAmount = 0;
  refundReason = '';
  cancelMembershipOnRefund = true;

  ngOnInit(): void {
    this.loadPayments();
    this.loadPendingMemberships();
  }

  ngOnDestroy(): void {
    this.stopQrPolling();
  }

  loadPendingMemberships(): void {
    this.gymApi.getMemberships({ status: 'PENDING', page: 0, size: 100 }).subscribe({
      next: (res) => this.pendingMemberships.set(res.content || [])
    });
  }

  loadPayments(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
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

  openDirectModal(): void {
    this.loadPendingMemberships();
    this.formMembershipId = null;
    this.directMethod = 'CASH';
    this.bankRef = '';
    this.confirmedImmediately = true;
    this.directNotes = '';
    this.directModalOpen.set(true);
  }

  openQrCreateModal(): void {
    this.loadPendingMemberships();
    this.formMembershipId = null;
    this.qrCreateModalOpen.set(true);
  }

  closeModals(): void {
    if (this.submitting()) return;
    this.directModalOpen.set(false);
    this.qrCreateModalOpen.set(false);
    this.refundModalOpen.set(false);
  }

  submitDirectPayment(): void {
    if (!this.formMembershipId) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.selectPendingOrder'));
      return;
    }
    this.submitting.set(true);
    this.gymApi
      .createDirectPayment({
        membershipId: this.formMembershipId,
        method: this.directMethod,
        confirmedImmediately: this.confirmedImmediately,
        bankTransactionRef: this.bankRef.trim() || undefined,
        notes: this.directNotes.trim() || undefined
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.directModalOpen.set(false);
          this.toast.success(this.i18n.t('payment.toastRecorded'));
          this.loadPayments();
          this.loadPendingMemberships();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
      });
  }

  submitQrCreate(): void {
    if (!this.formMembershipId) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.selectPendingOrder'));
      return;
    }
    const existingValidQr = this.payments().find(
      (p) => p.membershipId === this.formMembershipId && this.canOpenQr(p)
    );
    if (existingValidQr) {
      this.qrCreateModalOpen.set(false);
      this.viewQrPayment(existingValidQr);
      return;
    }
    this.submitting.set(true);
    this.gymApi
      .createQrPayment({ membershipId: this.formMembershipId })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (p) => {
          this.qrCreateModalOpen.set(false);
          this.activeQrPayment.set(p);
          this.startQrPolling();
          this.loadPayments();
        },
        error: (err) => this.toast.error(this.i18n.t('payment.toastCreateQrError'), err?.error?.message || this.i18n.t('payment.toastCreateQrError'))
      });
  }

  isQrMethod(method: PaymentMethod | string | null | undefined): boolean {
    return method === 'MB_BANK' || method === 'VIETQR';
  }

  isQrExpired(p: PaymentDto | null | undefined, nowMs: number = Date.now()): boolean {
    if (!p || !p.expiresAt) return false;
    return new Date(p.expiresAt).getTime() <= nowMs;
  }

  canOpenQr(p: PaymentDto): boolean {
    if (!p || !this.isQrMethod(p.method) || p.status !== 'PENDING') return false;
    if (p.membershipStatus && p.membershipStatus !== 'PENDING') return false;
    if (this.isQrExpired(p)) return false;
    return true;
  }

  viewQrPayment(p: PaymentDto): void {
    if (!this.canOpenQr(p)) {
      this.toast.warning(this.i18n.t('payment.toastUnavailableTitle'), this.i18n.t('payment.toastUnavailableMsg'));
      return;
    }
    this.activeQrPayment.set(p);
    this.startQrPolling();
    if (!p.qrImageUrl) {
      this.gymApi.getPaymentById(p.id).subscribe({
        next: (fresh) => this.handlePolledQrPayment(fresh, false)
      });
    }
  }

  closeQrViewModal(): void {
    this.stopQrPolling();
    this.activeQrPayment.set(null);
  }

  private handlePolledQrPayment(fresh: PaymentDto, manualCheck: boolean): void {
    const statusStr = String(fresh.status);
    if (statusStr === 'SUCCESS' || statusStr === 'PAID') {
      this.closeQrViewModal();
      this.toast.success(
        this.i18n.t('payment.toastWebhookSuccessTitle'),
        this.i18n.t('payment.toastWebhookSuccessMsg')
      );
      this.loadPayments();
      this.loadPendingMemberships();
      return;
    }

    this.activeQrPayment.set(fresh);
    if (fresh.status !== 'PENDING' || this.isQrExpired(fresh)) {
      this.stopQrPolling();
      this.loadPayments();
      this.loadPendingMemberships();
      if (manualCheck) {
        this.toast.info(
          this.i18n.t('payment.toastNotReceivedTitle'),
          this.i18n.t('payment.toastNotReceivedMsg', { status: this.statusLabel(fresh.status) })
        );
      }
    } else if (manualCheck) {
      this.toast.info(
        this.i18n.t('payment.toastNotReceivedTitle'),
        this.i18n.t('payment.toastNotReceivedMsg', { status: this.statusLabel(fresh.status) })
      );
    }
  }

  private startQrPolling(): void {
    this.stopQrPolling();
    if (!isPlatformBrowser(this.platformId)) return;
    this.qrPollTimer = setInterval(() => {
      const cur = this.activeQrPayment();
      if (!cur || cur.status !== 'PENDING' || this.isQrExpired(cur)) {
        this.stopQrPolling();
        if (cur && this.isQrExpired(cur)) {
          this.loadPayments();
          this.loadPendingMemberships();
        }
        return;
      }
      if (this.qrPollSub) {
        return;
      }
      this.qrPollSub = this.gymApi
        .getPaymentById(cur.id)
        .pipe(finalize(() => { this.qrPollSub = null; }))
        .subscribe({
          next: (fresh) => this.handlePolledQrPayment(fresh, false)
        });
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

  refreshQrStatus(): void {
    const cur = this.activeQrPayment();
    if (!cur) return;
    this.gymApi.getPaymentById(cur.id).subscribe({
      next: (fresh) => this.handlePolledQrPayment(fresh, true)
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

  openRefundModal(p: PaymentDto): void {
    this.refundTarget.set(p);
    this.refundAmount = p.amount;
    this.refundReason = '';
    this.cancelMembershipOnRefund = true;
    this.refundModalOpen.set(true);
  }

  submitRefund(): void {
    const target = this.refundTarget();
    if (!target || !this.refundReason.trim() || this.refundAmount <= 0) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.refundAmountAndReason'));
      return;
    }
    this.submitting.set(true);
    this.gymApi
      .refundPayment(target.id, {
        refundAmount: Number(this.refundAmount),
        reason: this.refundReason.trim(),
        cancelMembership: this.cancelMembershipOnRefund
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.refundModalOpen.set(false);
          this.toast.success(this.i18n.t('payment.toastRefunded'));
          this.loadPayments();
        },
        error: (err) => this.toast.error(this.i18n.t('payment.toastRefundError'), err?.error?.message || this.i18n.t('payment.toastRefundError'))
      });
  }

  bankDisplayName(bankCode?: string | null): string {
    if (!bankCode || bankCode.toUpperCase() === 'MBBANK' || bankCode.toUpperCase() === 'MB_BANK' || bankCode === '970422') {
      return this.i18n.t('payment.mbBankDisplay');
    }
    return bankCode;
  }

  methodLabel(m: PaymentMethod): string {
    if (m === 'MB_BANK') return this.i18n.t('payment.methodLabelMb');
    if (m === 'CASH') return this.i18n.t('payment.methodLabelCash');
    if (m === 'BANK_TRANSFER') return this.i18n.t('payment.methodLabelTransfer');
    return this.i18n.t('payment.methodLabelVietQr');
  }

  statusLabel(s: PaymentStatus): string {
    const map: Record<PaymentStatus, string> = {
      SUCCESS: this.i18n.t('payment.statusSuccess'),
      PENDING: this.i18n.t('payment.statusPending'),
      REVIEW_REQUIRED: this.i18n.t('payment.statusReview'),
      EXPIRED: this.i18n.t('payment.statusExpired'),
      FAILED: this.i18n.t('payment.statusFailed'),
      REFUNDED: this.i18n.t('payment.statusRefunded')
    };
    return map[s] || s;
  }

  statusClass(s: PaymentStatus): string {
    if (s === 'SUCCESS') return 'gp-badge-success';
    if (s === 'PENDING' || s === 'REVIEW_REQUIRED') return 'gp-badge-warning';
    if (s === 'REFUNDED' || s === 'EXPIRED') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }

  formatDateTime(iso: string): string {
    return this.i18n.formatDateTime(iso);
  }
}
