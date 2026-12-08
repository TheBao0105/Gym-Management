import { Component, OnDestroy, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { GymApiService } from '../../../core/services/gym-api.service';
import { ToastService } from '../../../core/services/toast.service';
import {
  MembershipDto,
  PackageDto,
  PaymentDto,
  PaymentMethod,
  PaymentStatus
} from '../../../core/models/api.models';
import { Subscription, forkJoin, finalize } from 'rxjs';

@Component({
  selector: 'app-member-payment',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">Gói tập & Thanh toán</h1>
          <p class="gp-page-subtitle">Quản lý gói tập hiện tại, đăng ký gói mới hoặc gia hạn bằng VietQR</p>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>Đang tải thông tin gói tập & thanh toán...</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>Không thể tải dữ liệu</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadAll()">Thử lại</button>
      </div>

      <ng-container *ngIf="!loading() && !error()">
        <!-- Pending Membership Banner -->
        <div class="gp-alert gp-alert-warning" *ngIf="pendingMembership() as pend" style="margin-bottom: 18px;">
          <div style="flex:1;">
            <strong>Bạn có đơn đăng ký đang chờ thanh toán:</strong>
            {{ pend.packageName }} ({{ pend.priceAtPurchase | number:'1.0-0' }} đ).
          </div>
          <button type="button" class="btn btn-primary btn-sm" [disabled]="creatingQr()" (click)="payMembershipQr(pend)">
            {{ creatingQr() ? 'Đang tạo QR...' : 'Thanh toán VietQR ngay' }}
          </button>
        </div>

        <!-- Active Membership Card -->
        <div class="gp-card gp-card-pad" style="margin-bottom: 20px;" *ngIf="activeMembership() as act">
          <div class="gp-active-ms-row">
            <div>
              <span class="gp-badge gp-badge-success">Gói đang hiệu lực</span>
              <h2 style="font-size:1.25rem;font-weight:700;color:var(--gp-heading);margin-top:8px;">
                {{ act.packageName }}
              </h2>
              <p class="gp-ms-dates tabular-nums">
                Từ {{ act.startDate }} đến <strong>{{ act.endDate }}</strong> · Giá {{ act.priceAtPurchase | number:'1.0-0' }} đ
              </p>
            </div>
            <button type="button" class="btn btn-secondary" [disabled]="submitting()" (click)="renewActive(act)">
              Gia hạn thêm {{ act.durationDays }} ngày
            </button>
          </div>
        </div>

        <!-- Package Catalog (ME-02) -->
        <h2 class="gp-section-heading">Bảng giá gói tập GymPro</h2>
        <div class="gp-pkg-grid" style="margin-bottom: 24px;">
          <div class="gp-card gp-pkg-card" *ngFor="let p of packages()" [class.is-popular]="p.popular">
            <div class="gp-pkg-head">
              <span class="gp-badge gp-badge-neutral">{{ p.category || 'STANDARD' }}</span>
              <span class="gp-badge gp-badge-info" *ngIf="p.popular">Phổ biến nhất</span>
            </div>

            <h3 class="gp-pkg-name">{{ p.name }}</h3>
            <div class="gp-pkg-price tabular-nums">
              <strong>{{ p.price | number:'1.0-0' }} đ</strong>
              <span *ngIf="p.originalPrice" class="gp-pkg-orig">{{ p.originalPrice | number:'1.0-0' }} đ</span>
              <span class="gp-pkg-dur">/ {{ p.durationDays }} ngày</span>
            </div>

            <p class="gp-pkg-desc" *ngIf="p.description">{{ p.description }}</p>

            <ul class="gp-pkg-benefits">
              <li *ngFor="let b of p.benefits">✓ {{ b }}</li>
              <li *ngIf="p.ptSessionsIncluded > 0">✓ Tặng {{ p.ptSessionsIncluded }} buổi PT 1-1</li>
              <li *ngIf="p.allowSauna">✓ Sử dụng Sauna & Steam</li>
            </ul>

            <button
              type="button"
              class="btn btn-primary"
              style="width:100%;margin-top:auto;"
              [disabled]="submitting() || creatingQr()"
              (click)="registerPackage(p)"
            >
              Đăng ký & Thanh toán QR
            </button>
          </div>
        </div>

        <!-- Personal Payment History (ME-06) -->
        <div class="gp-card">
          <div class="gp-card-pad" style="border-bottom:1px solid var(--gp-border);">
            <h3 style="font-size:1rem;font-weight:700;color:var(--gp-heading);">Lịch sử giao dịch của bạn</h3>
          </div>

          <div class="gp-state-box" *ngIf="payments().length === 0" style="padding:36px 20px;">
            <h3>Chưa có giao dịch thanh toán nào</h3>
          </div>

          <div class="gp-table-wrap" *ngIf="payments().length > 0">
            <table class="gp-table">
              <thead>
                <tr>
                  <th>Mã GD</th>
                  <th>Gói tập</th>
                  <th>Số tiền</th>
                  <th>Phương thức</th>
                  <th>Trạng thái</th>
                  <th>Thời gian</th>
                  <th class="text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody>
                <tr *ngFor="let pay of payments()">
                  <td class="mono">{{ pay.paymentCode }}</td>
                  <td>{{ pay.packageName }}</td>
                  <td class="tabular-nums"><strong>{{ pay.amount | number:'1.0-0' }} đ</strong></td>
                  <td>{{ methodLabel(pay.method) }}</td>
                  <td>
                    <span class="gp-badge" [ngClass]="statusClass(pay.status)">
                      {{ statusLabel(pay.status) }}
                    </span>
                    <div class="gp-cell-reason" *ngIf="pay.failureReason && (pay.status === 'FAILED' || pay.status === 'REVIEW_REQUIRED')">
                      {{ pay.failureReason }}
                    </div>
                  </td>
                  <td class="tabular-nums">{{ formatDateTime(pay.paidAt || pay.createdAt) }}</td>
                  <td class="text-right">
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      *ngIf="canOpenQr(pay)"
                      (click)="openQrModal(pay)"
                    >
                      Mở QR
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </ng-container>

      <!-- VietQR Modal with Real Status Polling -->
      <div class="gp-modal-backdrop" *ngIf="activeQrPayment() as qr" (click)="closeQrModal()">
        <div class="gp-modal" style="max-width:480px;" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>Thanh toán chuyển khoản MB Bank VietQR</h3>
            <button type="button" class="gp-modal-close" (click)="closeQrModal()">✕</button>
          </div>
          <div class="gp-modal-body" style="text-align:center;">
            <img
              *ngIf="qr.qrImageUrl && qr.status === 'PENDING' && !isQrExpired(qr)"
              [src]="qr.qrImageUrl"
              alt="MB Bank VietQR Payment"
              style="width:240px;max-width:100%;border-radius:12px;border:1px solid var(--gp-border);margin:0 auto 14px;"
            />

            <div class="gp-alert gp-alert-success" *ngIf="qr.status === 'SUCCESS'" style="margin-bottom:14px;text-align:left;">
              <strong>Thanh toán thành công!</strong> Giao dịch đã được xác nhận tự động và gói tập của bạn đã kích hoạt.
            </div>

            <div class="gp-alert gp-alert-warning" *ngIf="qr.status === 'EXPIRED' || (qr.status === 'PENDING' && isQrExpired(qr))" style="margin-bottom:14px;text-align:left;">
              <strong>Mã QR đã hết hạn thanh toán.</strong> Vui lòng đóng cửa sổ và tạo mã QR mới để tiếp tục thanh toán.
            </div>

            <div class="gp-alert gp-alert-danger" *ngIf="qr.status === 'FAILED'" style="margin-bottom:14px;text-align:left;">
              <strong>Giao dịch thất bại / đã hủy.</strong> {{ qr.failureReason || 'Vui lòng tạo lại mã QR nếu bạn vẫn muốn đăng ký gói tập.' }}
            </div>

            <div class="gp-alert gp-alert-warning" *ngIf="qr.status === 'REVIEW_REQUIRED'" style="margin-bottom:14px;text-align:left;">
              <strong>Giao dịch đang chờ đối soát:</strong> {{ qr.failureReason || 'Hệ thống đã ghi nhận chuyển khoản và đang kiểm tra thủ công.' }}
            </div>

            <div class="gp-qr-details">
              <div><span>Ngân hàng nhận:</span> <strong>{{ bankDisplayName(qr.bankCode) }}</strong></div>
              <div><span>Số tài khoản:</span> <strong class="mono">{{ qr.bankAccountNo || 'Theo mã QR' }}</strong></div>
              <div *ngIf="qr.bankAccountName"><span>Chủ tài khoản:</span> <strong>{{ qr.bankAccountName }}</strong></div>
              <div><span>Số tiền:</span> <strong class="tabular-nums">{{ qr.amount | number:'1.0-0' }} đ</strong></div>
              <div><span>Nội dung CK:</span> <strong class="mono">{{ qr.transferContent || qr.paymentCode }}</strong></div>
              <div *ngIf="qr.expiresAt && qr.status === 'PENDING'">
                <span>Hiệu lực còn lại:</span>
                <strong class="tabular-nums">{{ remainingTimeText() }}</strong>
              </div>
              <div>
                <span>Trạng thái:</span>
                <span class="gp-badge" [ngClass]="statusClass(effectiveQrStatus(qr))">{{ statusLabel(effectiveQrStatus(qr)) }}</span>
              </div>
            </div>

            <p class="gp-polling-hint" *ngIf="qr.status === 'PENDING' && !isQrExpired(qr)">
              Hệ thống tự động xác nhận qua SePay Webhook (kiểm tra mỗi 3 giây). Vui lòng giữ đúng số tiền và nội dung chuyển khoản.
            </p>
          </div>
          <div class="gp-modal-footer">
            <button
              type="button"
              class="btn btn-secondary"
              *ngIf="qr.status === 'PENDING'"
              (click)="checkQrNow(true)"
            >
              Kiểm tra trạng thái
            </button>
            <button type="button" class="btn btn-primary" (click)="closeQrModal()">Đóng</button>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .gp-active-ms-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 16px;
      flex-wrap: wrap;
    }
    .gp-ms-dates { font-size: 0.875rem; color: var(--gp-muted); margin-top: 4px; }
    .gp-section-heading { font-size: 1.0625rem; font-weight: 700; color: var(--gp-heading); margin-bottom: 14px; }
    .gp-pkg-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(270px, 1fr));
      gap: 16px;
    }
    .gp-pkg-card {
      padding: 22px;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .gp-pkg-card.is-popular {
      border-color: #2563eb;
      box-shadow: 0 4px 14px rgba(37, 99, 235, 0.12);
    }
    .gp-pkg-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
    .gp-pkg-name { font-size: 1.125rem; font-weight: 700; color: var(--gp-heading); }
    .gp-pkg-price { display: flex; align-items: baseline; gap: 8px; flex-wrap: wrap; }
    .gp-pkg-price strong { font-size: 1.375rem; font-weight: 700; color: #2563eb; }
    .gp-pkg-orig { font-size: 0.85rem; color: var(--gp-subtle); text-decoration: line-through; }
    .gp-pkg-dur { font-size: 0.85rem; color: var(--gp-muted); }
    .gp-pkg-desc { font-size: 0.8125rem; color: var(--gp-muted); }
    .gp-pkg-benefits {
      list-style: none;
      display: flex;
      flex-direction: column;
      gap: 6px;
      font-size: 0.8125rem;
      color: var(--gp-text);
      margin-bottom: 8px;
    }
    .gp-qr-details {
      text-align: left;
      background: #f8fafc;
      border: 1px solid var(--gp-border);
      border-radius: 10px;
      padding: 12px 14px;
      display: flex;
      flex-direction: column;
      gap: 7px;
      font-size: 0.875rem;
    }
    .gp-qr-details div { display: flex; justify-content: space-between; gap: 8px; }
    .gp-polling-hint { margin-top: 12px; font-size: 0.78rem; color: var(--gp-muted); }
    .gp-cell-reason { font-size: 0.75rem; color: var(--gp-muted); margin-top: 3px; max-width: 240px; }
    .text-right { text-align: right; }
  `]
})
export class MemberPaymentComponent implements OnInit, OnDestroy {
  private readonly gymApi = inject(GymApiService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);

  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);
  creatingQr = signal(false);

  packages = signal<PackageDto[]>([]);
  memberships = signal<MembershipDto[]>([]);
  payments = signal<PaymentDto[]>([]);

  activeMembership = signal<MembershipDto | null>(null);
  pendingMembership = signal<MembershipDto | null>(null);
  activeQrPayment = signal<PaymentDto | null>(null);
  remainingSeconds = signal<number>(0);

  private pollTimer: ReturnType<typeof setInterval> | null = null;
  private countdownTimer: ReturnType<typeof setInterval> | null = null;
  private pollSub: Subscription | null = null;

  ngOnInit(): void {
    this.loadAll();
  }

  ngOnDestroy(): void {
    this.stopPolling();
  }

  loadAll(): void {
    this.loading.set(true);
    this.error.set(null);
    forkJoin({
      pkgs: this.gymApi.getPackages({ status: 'ACTIVE', page: 0, size: 50 }),
      ms: this.gymApi.getMyMemberships({ page: 0, size: 20 }),
      pay: this.gymApi.getPaymentHistory({ page: 0, size: 20 })
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ pkgs, ms, pay }) => {
          this.packages.set(pkgs.content || []);
          const list = ms.content || [];
          const today = this.todayIsoDate();
          this.memberships.set(list);
          this.activeMembership.set(
            list.find((m) => m.status === 'ACTIVE' && m.validForUse) ||
            list.find((m) => m.status === 'ACTIVE' && (!m.endDate || m.endDate >= today)) ||
            null
          );
          this.pendingMembership.set(list.find((m) => m.status === 'PENDING') || null);
          this.payments.set(pay.content || []);
        },
        error: (err) => this.error.set(err?.error?.message || 'Không thể tải dữ liệu gói tập.')
      });
  }

  registerPackage(pkg: PackageDto): void {
    this.submitting.set(true);
    this.gymApi
      .createMembership({ packageId: pkg.id })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (ms) => {
          this.payMembershipQr(ms);
          this.loadAll();
        },
        error: (err) => this.toast.error('Không thể đăng ký gói', err?.error?.message || 'Kiểm tra lại đơn hiện có.')
      });
  }

  renewActive(ms: MembershipDto): void {
    this.submitting.set(true);
    this.gymApi
      .renewMembership(ms.id, { packageId: ms.packageId })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (newMs) => {
          this.payMembershipQr(newMs);
          this.loadAll();
        },
        error: (err) => this.toast.error('Gia hạn thất bại', err?.error?.message || 'Không thể tạo đơn gia hạn.')
      });
  }

  payMembershipQr(ms: MembershipDto): void {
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
      .pipe(finalize(() => this.creatingQr.set(false)))
      .subscribe({
        next: (pay) => {
          this.openQrModal(pay);
          this.loadAll();
        },
        error: (err) => this.toast.error('Không thể tạo VietQR', err?.error?.message || 'Thử lại sau.')
      });
  }

  isQrMethod(method: PaymentMethod | string | null | undefined): boolean {
    return method === 'MB_BANK' || method === 'VIETQR';
  }

  isQrExpired(pay: PaymentDto | null | undefined, nowMs: number = Date.now()): boolean {
    if (!pay || !pay.expiresAt) return false;
    return new Date(pay.expiresAt).getTime() <= nowMs;
  }

  effectiveQrStatus(pay: PaymentDto): PaymentStatus {
    if (pay.status === 'PENDING' && this.isQrExpired(pay)) {
      return 'EXPIRED';
    }
    return pay.status;
  }

  canOpenQr(pay: PaymentDto): boolean {
    if (!pay || !this.isQrMethod(pay.method) || pay.status !== 'PENDING') return false;
    if (pay.membershipStatus && pay.membershipStatus !== 'PENDING') return false;
    if (this.isQrExpired(pay)) return false;
    return true;
  }

  openQrModal(pay: PaymentDto): void {
    if (!this.canOpenQr(pay)) {
      this.toast.warning('Giao dịch không khả dụng', 'Chỉ có thể mở mã VietQR cho giao dịch đang chờ thanh toán và còn hiệu lực.');
      return;
    }
    this.activeQrPayment.set(pay);
    this.syncRemainingSeconds(pay);
    this.startPolling();
    this.startCountdown();
    if (!pay.qrImageUrl) {
      this.checkQrNow();
    }
  }

  closeQrModal(): void {
    this.stopPolling();
    this.activeQrPayment.set(null);
  }

  checkQrNow(manual = false): void {
    const cur = this.activeQrPayment();
    if (!cur) return;
    if (this.pollSub) {
      if (!manual) return;
      this.pollSub.unsubscribe();
      this.pollSub = null;
    }
    this.pollSub = this.gymApi
      .getPaymentById(cur.id)
      .pipe(finalize(() => { this.pollSub = null; }))
      .subscribe({
        next: (fresh) => {
          const statusStr = String(fresh.status);
          if (statusStr === 'SUCCESS' || statusStr === 'PAID') {
            this.closeQrModal();
            this.toast.success('Thanh toán thành công', 'Gói tập của bạn đã được kích hoạt!');
            this.loadAll();
            return;
          }
          this.activeQrPayment.set(fresh);
          this.syncRemainingSeconds(fresh);
          if (fresh.status !== 'PENDING' || this.isQrExpired(fresh)) {
            this.stopPolling();
            this.loadAll();
          } else if (manual) {
            this.toast.info('Chưa nhận được tiền', 'Hệ thống đang tự động kiểm tra giao dịch mỗi 3 giây.');
          }
        }
      });
  }

  private startPolling(): void {
    this.stopPolling();
    if (!isPlatformBrowser(this.platformId)) return;
    this.pollTimer = setInterval(() => {
      const cur = this.activeQrPayment();
      if (!cur || cur.status !== 'PENDING' || this.isQrExpired(cur)) {
        this.stopPolling();
        if (cur && this.isQrExpired(cur)) {
          this.loadAll();
        }
        return;
      }
      this.checkQrNow();
    }, 3000);
  }

  private startCountdown(): void {
    if (this.countdownTimer) {
      clearInterval(this.countdownTimer);
      this.countdownTimer = null;
    }
    if (!isPlatformBrowser(this.platformId)) return;
    this.countdownTimer = setInterval(() => {
      const cur = this.activeQrPayment();
      if (!cur || cur.status !== 'PENDING') {
        if (this.countdownTimer) {
          clearInterval(this.countdownTimer);
          this.countdownTimer = null;
        }
        return;
      }
      this.syncRemainingSeconds(cur);
      if (this.remainingSeconds() <= 0) {
        if (this.countdownTimer) {
          clearInterval(this.countdownTimer);
          this.countdownTimer = null;
        }
        this.checkQrNow();
      }
    }, 1000);
  }

  private syncRemainingSeconds(pay: PaymentDto | null): void {
    if (!pay || !pay.expiresAt) {
      this.remainingSeconds.set(0);
      return;
    }
    const diffSec = Math.max(0, Math.floor((new Date(pay.expiresAt).getTime() - Date.now()) / 1000));
    this.remainingSeconds.set(diffSec);
  }

  remainingTimeText(): string {
    const total = this.remainingSeconds();
    const mins = Math.floor(total / 60);
    const secs = total % 60;
    return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }

  private stopPolling(): void {
    if (this.pollTimer) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
    if (this.countdownTimer) {
      clearInterval(this.countdownTimer);
      this.countdownTimer = null;
    }
    if (this.pollSub) {
      this.pollSub.unsubscribe();
      this.pollSub = null;
    }
  }

  bankDisplayName(bankCode?: string | null): string {
    if (!bankCode || bankCode.toUpperCase() === 'MBBANK' || bankCode.toUpperCase() === 'MB_BANK' || bankCode === '970422') {
      return 'MB Bank (BIN 970422)';
    }
    return bankCode;
  }

  methodLabel(m: PaymentMethod): string {
    if (m === 'MB_BANK') return 'MB Bank QR';
    if (m === 'VIETQR') return 'VietQR';
    if (m === 'CASH') return 'Tiền mặt';
    if (m === 'BANK_TRANSFER') return 'Chuyển khoản';
    return m;
  }

  statusLabel(s: PaymentStatus): string {
    const map: Record<PaymentStatus, string> = {
      SUCCESS: 'Thành công',
      PENDING: 'Chờ thanh toán',
      EXPIRED: 'Hết hạn',
      FAILED: 'Thất bại',
      REVIEW_REQUIRED: 'Cần đối soát',
      REFUNDED: 'Đã hoàn tiền'
    };
    return map[s] || s;
  }

  statusClass(s: PaymentStatus): string {
    if (s === 'SUCCESS') return 'gp-badge-success';
    if (s === 'PENDING' || s === 'REVIEW_REQUIRED') return 'gp-badge-warning';
    if (s === 'EXPIRED' || s === 'REFUNDED') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }

  private todayIsoDate(): string {
    const parts = new Intl.DateTimeFormat('en-GB', {
      timeZone: 'Asia/Ho_Chi_Minh',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit'
    }).formatToParts(new Date());
    const year = parts.find((p) => p.type === 'year')?.value;
    const month = parts.find((p) => p.type === 'month')?.value;
    const day = parts.find((p) => p.type === 'day')?.value;
    return `${year}-${month}-${day}`;
  }

  formatDateTime(iso: string): string {
    try {
      return new Date(iso).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' });
    } catch {
      return iso;
    }
  }
}
