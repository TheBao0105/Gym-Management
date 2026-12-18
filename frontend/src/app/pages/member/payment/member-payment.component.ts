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
  templateUrl: './member-payment.component.html',
  styleUrl: './member-payment.component.scss'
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
