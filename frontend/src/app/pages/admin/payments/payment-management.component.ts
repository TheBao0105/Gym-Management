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
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'payment.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'payment.subtitle' | t }}</p>
        </div>
        <div style="display:flex;gap:10px;flex-wrap:wrap;">
          <button type="button" class="btn btn-primary" (click)="openQrCreateModal()">
            {{ 'payment.createQrBtn' | t }}
          </button>
        </div>
      </div>

      <!-- Filter -->
      <div class="gp-card gp-card-pad" style="margin-bottom: 18px;">
        <div class="gp-toolbar">
          <div class="gp-search-box">
            <input
              type="text"
              class="gp-input"
              [(ngModel)]="keyword"
              (keyup.enter)="search()"
              [placeholder]="'payment.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 185px;" [(ngModel)]="methodFilter" (change)="search()">
            <option value="">{{ 'payment.allMethods' | t }}</option>
            <option value="MB_BANK">{{ 'payment.methodMbBank' | t }}</option>
            <option value="VIETQR">{{ 'payment.methodVietQrLegacy' | t }}</option>
            <option value="BANK_TRANSFER">{{ 'payment.methodTransferLegacy' | t }}</option>
            <option value="CASH">{{ 'payment.methodCashLegacy' | t }}</option>
          </select>
          <select class="gp-select" style="width: 195px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="SUCCESS">{{ 'payment.statusSuccessOpt' | t }}</option>
            <option value="PENDING">{{ 'payment.statusPendingOpt' | t }}</option>
            <option value="REVIEW_REQUIRED">{{ 'payment.statusReviewOpt' | t }}</option>
            <option value="EXPIRED">{{ 'payment.statusExpiredOpt' | t }}</option>
            <option value="FAILED">{{ 'payment.statusFailedOpt' | t }}</option>
            <option value="REFUNDED">{{ 'payment.statusRefundedOpt' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'payment.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'payment.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadPayments()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && payments().length === 0">
        <h3>{{ 'payment.emptyTitle' | t }}</h3>
        <p>{{ 'payment.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && payments().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'payment.colCode' | t }}</th>
                <th>{{ 'payment.colMember' | t }}</th>
                <th>{{ 'payment.colPackage' | t }}</th>
                <th>{{ 'payment.colAmount' | t }}</th>
                <th>{{ 'payment.colMethod' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th>{{ 'payment.colTime' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let p of payments()">
                <td class="mono">{{ p.paymentCode }}</td>
                <td>
                  <div class="gp-cell-title">{{ p.memberName }}</div>
                  <div class="gp-cell-sub mono">{{ p.memberCode }}</div>
                </td>
                <td>
                  <div class="gp-cell-title">{{ p.packageName }}</div>
                  <div class="gp-cell-sub">{{ p.membershipStatus }}</div>
                </td>
                <td class="tabular-nums">
                  <strong>{{ p.amount | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</strong>
                  <div class="gp-cell-sub" *ngIf="p.receivedAmount != null && p.status === 'REVIEW_REQUIRED'">
                    {{ 'payment.receivedPrefix' | t }} {{ p.receivedAmount | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}
                  </div>
                </td>
                <td><span class="gp-badge gp-badge-neutral">{{ methodLabel(p.method) }}</span></td>
                <td>
                  <span class="gp-badge" [ngClass]="statusClass(p.status)">
                    {{ statusLabel(p.status) }}
                  </span>
                  <div class="gp-cell-sub" *ngIf="p.failureReason && (p.status === 'REVIEW_REQUIRED' || p.status === 'FAILED')">
                    {{ p.failureReason }}
                  </div>
                </td>
                <td class="tabular-nums">{{ formatDateTime(p.paidAt || p.createdAt) }}</td>
                <td class="text-right">
                  <div class="gp-row-actions">
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      *ngIf="canOpenQr(p)"
                      (click)="viewQrPayment(p)"
                    >
                      {{ 'payment.viewQrBtn' | t }}
                    </button>
                    <button
                      type="button"
                      class="btn btn-danger btn-sm"
                      *ngIf="p.status === 'PENDING'"
                      (click)="askCancel(p)"
                    >
                      {{ 'payment.cancelTxBtn' | t }}
                    </button>
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      *ngIf="auth.isAdmin() && p.status === 'SUCCESS'"
                      (click)="openRefundModal(p)"
                    >
                      {{ 'payment.refundBtn' | t }}
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <app-pagination
          [page]="page()"
          [size]="size"
          [totalElements]="totalElements()"
          [totalPages]="totalPages()"
          (pageChange)="onPageChange($event)"
        ></app-pagination>
      </div>

      <!-- Direct Counter Payment Modal -->
      <div class="gp-modal-backdrop" *ngIf="directModalOpen()" (click)="closeModals()">
        <div class="gp-modal" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'payment.directModalTitle' | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <div class="gp-field">
              <label class="gp-label">{{ 'payment.pendingMsLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="formMembershipId" name="formMembershipId">
                <option [ngValue]="null">{{ 'payment.selectPendingMsOpt' | t }}</option>
                <option *ngFor="let ms of pendingMemberships()" [ngValue]="ms.id">
                  {{ ms.memberCode }} — {{ ms.memberName }} · {{ ms.packageName }} ({{ ms.priceAtPurchase | number:'1.0-0' }} {{ 'common.currencySymbol' | t }})
                </option>
              </select>
            </div>

            <div class="gp-field">
              <label class="gp-label">{{ 'payment.collectMethodLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="directMethod" name="directMethod">
                <option value="CASH">{{ 'payment.cashAtCounterOpt' | t }}</option>
                <option value="BANK_TRANSFER">{{ 'payment.transferAtCounterOpt' | t }}</option>
              </select>
            </div>

            <div class="gp-field" *ngIf="directMethod === 'BANK_TRANSFER'">
              <label class="gp-label">{{ 'payment.bankRefLabel' | t }}</label>
              <input type="text" class="gp-input mono" [(ngModel)]="bankRef" name="bankRef" placeholder="FT260..." />
            </div>

            <label class="gp-checkbox-row">
              <input type="checkbox" [(ngModel)]="confirmedImmediately" name="confirmedImmediately" />
              <span>{{ 'payment.confirmImmediateCheck' | t }}</span>
            </label>

            <div class="gp-field">
              <label class="gp-label">{{ 'common.notes' | t }}</label>
              <textarea class="gp-textarea" rows="2" [(ngModel)]="directNotes" name="directNotes"></textarea>
            </div>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.cancel' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="submitDirectPayment()" [disabled]="submitting()">
              {{ (submitting() ? 'common.processing' : 'payment.savePaymentBtn') | t }}
            </button>
          </div>
        </div>
      </div>

      <!-- Generate QR Modal -->
      <div class="gp-modal-backdrop" *ngIf="qrCreateModalOpen()" (click)="closeModals()">
        <div class="gp-modal" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'payment.qrModalCreateTitle' | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <div class="gp-field">
              <label class="gp-label">{{ 'payment.qrPendingMsLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="formMembershipId" name="qrMembershipId">
                <option [ngValue]="null">{{ 'payment.selectOrderOpt' | t }}</option>
                <option *ngFor="let ms of pendingMemberships()" [ngValue]="ms.id">
                  {{ ms.memberCode }} — {{ ms.memberName }} · {{ ms.packageName }} ({{ ms.priceAtPurchase | number:'1.0-0' }} {{ 'common.currencySymbol' | t }})
                </option>
              </select>
            </div>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.cancel' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="submitQrCreate()" [disabled]="submitting()">
              {{ (submitting() ? 'payment.creatingQr' : 'payment.generateVietQrBtn') | t }}
            </button>
          </div>
        </div>
      </div>

      <!-- View Active QR Payment Modal -->
      <div class="gp-modal-backdrop" *ngIf="activeQrPayment()" (click)="closeQrViewModal()">
        <div class="gp-modal" style="max-width:480px;" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'payment.qrViewTitleAdmin' | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeQrViewModal()">✕</button>
          </div>
          <div class="gp-modal-body" style="text-align:center;" *ngIf="activeQrPayment() as qr">
            <img
              *ngIf="qr.qrImageUrl && qr.status === 'PENDING'"
              [src]="qr.qrImageUrl"
              alt="MB Bank VietQR"
              style="width:240px;max-width:100%;border-radius:12px;border:1px solid var(--gp-border);margin:0 auto 14px;"
            />
            <div class="gp-qr-info-box">
              <div><span>{{ 'payment.txCodeLabel' | t }}</span> <strong class="mono">{{ qr.paymentCode }}</strong></div>
              <div><span>{{ 'payment.bankNameLabel' | t }}</span> <strong>{{ bankDisplayName(qr.bankCode) }}</strong></div>
              <div><span>{{ 'payment.accountNoLabel' | t }}</span> <strong class="mono">{{ qr.bankAccountNo || ('payment.accountFromQr' | t) }}</strong></div>
              <div *ngIf="qr.bankAccountName"><span>{{ 'payment.accountHolderLabel' | t }}</span> <strong>{{ qr.bankAccountName }}</strong></div>
              <div><span>{{ 'payment.amountLabel' | t }}</span> <strong class="tabular-nums">{{ qr.amount | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</strong></div>
              <div><span>{{ 'payment.transferContentLabel' | t }}</span> <strong class="mono">{{ qr.transferContent || qr.paymentCode }}</strong></div>
              <div *ngIf="qr.expiresAt"><span>{{ 'payment.expiresAtLabel' | t }}</span> <strong class="tabular-nums">{{ formatDateTime(qr.expiresAt) }}</strong></div>
              <div><span>{{ 'payment.statusFieldLabel' | t }}</span> <span class="gp-badge" [ngClass]="statusClass(qr.status)">{{ statusLabel(qr.status) }}</span></div>
            </div>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="refreshQrStatus()">{{ 'payment.checkStatusBtn' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="closeQrViewModal()">{{ 'common.close' | t }}</button>
          </div>
        </div>
      </div>

      <!-- Refund Modal (ADMIN) -->
      <div class="gp-modal-backdrop" *ngIf="refundModalOpen()" (click)="closeModals()">
        <div class="gp-modal" style="max-width:460px;" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'payment.refundModalTitle' | t: { code: refundTarget()?.paymentCode } }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <div class="gp-field">
              <label class="gp-label">{{ 'payment.refundAmountLabel' | t }}</label>
              <input type="number" class="gp-input tabular-nums" [(ngModel)]="refundAmount" name="refundAmount" min="1" />
            </div>
            <div class="gp-field">
              <label class="gp-label">{{ 'payment.refundReasonLabel' | t }}</label>
              <textarea class="gp-textarea" rows="2" [(ngModel)]="refundReason" name="refundReason"></textarea>
            </div>
            <label class="gp-checkbox-row">
              <input type="checkbox" [(ngModel)]="cancelMembershipOnRefund" name="cancelMembershipOnRefund" />
              <span>{{ 'payment.cancelMsOnRefundCheck' | t }}</span>
            </label>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.cancel' | t }}</button>
            <button type="button" class="btn btn-danger" (click)="submitRefund()" [disabled]="submitting()">
              {{ 'payment.confirmRefundBtn' | t }}
            </button>
          </div>
        </div>
      </div>

      <app-confirm-dialog
        [open]="cancelDialogOpen()"
        [title]="'payment.cancelDialogTitle' | t"
        [message]="'payment.cancelDialogMsg' | t: { code: cancellingPayment()?.paymentCode || '' }"
        [confirmText]="'common.confirmCancel' | t"
        variant="danger"
        [showReasonInput]="true"
        [reasonLabel]="'payment.cancelReasonLabel' | t"
        [loading]="submitting()"
        (cancelled)="cancelDialogOpen.set(false)"
        (confirmed)="confirmCancel($event)"
      ></app-confirm-dialog>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; flex-wrap: wrap; }
    .text-right { text-align: right; }
    .gp-checkbox-row { display: flex; align-items: center; gap: 8px; font-size: 0.875rem; cursor: pointer; }
    .gp-qr-info-box {
      text-align: left;
      background: #f8fafc;
      border: 1px solid var(--gp-border);
      border-radius: 10px;
      padding: 12px 14px;
      display: flex;
      flex-direction: column;
      gap: 6px;
      font-size: 0.875rem;
    }
    .gp-qr-info-box div {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
    }
  `]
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
