import { Component, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule, Router } from '@angular/router';
import { GymDataService } from '../../../core/services/gym-data.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';
import { GymPackage, Invoice } from '../../../core/models/gym.model';

@Component({
  selector: 'app-member-payment',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule],
  template: `
    <div class="online-payment-page">
      <div class="page-header">
        <div>
          <h2>Cổng Thanh Toán Trực Tuyến & Gia Hạn Gói</h2>
          <p class="subtitle">Thanh toán an toàn qua chuẩn VietQR NAPAS 24/7, Cổng VNPay và Ví điện tử MoMo</p>
        </div>
        <div class="secure-badge">
          <span>🔒 BẢO MẬT SSL 256-BIT • LIÊN KẾT BANKING API</span>
        </div>
      </div>

      <!-- MAIN PAYMENT WORKFLOW -->
      <div class="payment-grid" *ngIf="!isSuccess()">
        <!-- LEFT: PACKAGE SELECTION -->
        <div class="panel">
          <div class="panel-header">
            <h3>1. Chọn Gói Tập Hoặc Dịch Vụ Gia Hạn</h3>
            <span class="badge badge-success">ƯU ĐÃI THÁNG NÀY</span>
          </div>

          <div class="packages-list">
            <div 
              *ngFor="let p of gymData.packages()" 
              class="pkg-select-card"
              [class.selected]="selectedPackageId() === p.id"
              (click)="selectedPackageId.set(p.id)"
            >
              <div class="select-radio">
                <input type="radio" [checked]="selectedPackageId() === p.id" name="pkgOption" />
              </div>
              <div class="pkg-info">
                <strong>{{ p.name }} ({{ p.durationMonths }} Tháng)</strong>
                <p>{{ p.description }}</p>
                <div class="pkg-perks">
                  <span *ngIf="p.ptSessionsIncluded > 0">✓ Tặng {{ p.ptSessionsIncluded }} buổi PT</span>
                  <span *ngIf="p.allowSauna">✓ Sauna thảo dược</span>
                </div>
              </div>
              <div class="pkg-price">
                <strong class="font-mono text-primary">{{ p.price | number }} đ</strong>
                <small *ngIf="p.originalPrice" class="orig font-mono">{{ p.originalPrice | number }} đ</small>
              </div>
            </div>
          </div>

          <!-- PROMO CODE BOX -->
          <div class="promo-box">
            <label class="form-label">Mã giảm giá / Khuyến mãi (Voucher):</label>
            <div class="promo-input-row">
              <input type="text" [(ngModel)]="voucherCode" placeholder="Nhập APEX2026 (-500k)..." class="form-control" />
              <button class="btn btn-secondary" (click)="applyVoucher()">Áp dụng</button>
            </div>
            <small *ngIf="discount() > 0" class="text-primary font-mono">
              ✓ Đã áp dụng mã APEX2026: Giảm ngay 500.000 VNĐ
            </small>
          </div>
        </div>

        <!-- RIGHT: PAYMENT GATEWAY & VIETQR SCANNER -->
        <div class="panel payment-gateway-panel">
          <div class="panel-header">
            <h3>2. Phương Thức Thanh Toán Trực Tuyến</h3>
            <span class="font-mono text-amber">⏳ Hết hạn sau: {{ countdownText() }}</span>
          </div>

          <!-- Method Tabs -->
          <div class="gateway-tabs">
            <button [class.active]="selectedMethod() === 'VIETQR'" (click)="selectedMethod.set('VIETQR')">
              ⚡ VietQR 24/7
            </button>
            <button [class.active]="selectedMethod() === 'VNPAY'" (click)="selectedMethod.set('VNPAY')">
              💳 Cổng VNPay
            </button>
            <button [class.active]="selectedMethod() === 'MOMO'" (click)="selectedMethod.set('MOMO')">
              📱 Ví MoMo
            </button>
          </div>

          <!-- VIETQR DISPLAY -->
          <div class="vietqr-box" *ngIf="selectedMethod() === 'VIETQR'">
            <div class="qr-container">
              <img 
                [src]="vietQrUrl()" 
                alt="Mã VietQR" 
                class="vietqr-canvas"
              />
              <span class="qr-scan-hint">Mở app Ngân hàng bất kỳ để quét mã NAPAS 24/7</span>
            </div>

            <!-- Transfer Details -->
            <div class="transfer-info-card">
              <div class="t-row">
                <span>Ngân hàng thụ hưởng:</span>
                <strong>VietinBank (ICB)</strong>
              </div>
              <div class="t-row">
                <span>Số tài khoản:</span>
                <div class="copy-cell">
                  <strong class="font-mono">108876543210</strong>
                  <button class="btn-copy" (click)="copyText('108876543210', 'Số tài khoản')">Sao chép</button>
                </div>
              </div>
              <div class="t-row">
                <span>Tên chủ tài khoản:</span>
                <strong>APEX GYM FITNESS OS</strong>
              </div>
              <div class="t-row">
                <span>Số tiền thanh toán:</span>
                <strong class="font-mono text-primary fs-lg">{{ finalAmount() | number }} VNĐ</strong>
              </div>
              <div class="t-row highlight-row">
                <span>Nội dung chuyển khoản:</span>
                <div class="copy-cell">
                  <strong class="font-mono text-cyan">{{ transferCode() }}</strong>
                  <button class="btn-copy" (click)="copyText(transferCode(), 'Nội dung chuyển khoản')">Sao chép</button>
                </div>
              </div>
            </div>

            <!-- Action Button -->
            <button class="btn btn-primary btn-confirm-pay" (click)="simulatePaid()">
              ⚡ Xác Nhận Đã Chuyển Khoản Thành Công
            </button>
            <p class="auto-note">
              * Hệ thống webhook tự động kiểm tra biến động số dư ngân hàng và kích hoạt gói sau 3-5 giây.
            </p>
          </div>

          <!-- VNPAY VIEW -->
          <div class="vnpay-box" *ngIf="selectedMethod() === 'VNPAY'">
            <div class="vnpay-logo-badge">VNPAY GATEWAY</div>
            <p>Hỗ trợ thanh toán quét mã QR trên 35+ ứng dụng ngân hàng và ví điện tử VNPAY.</p>
            <div class="amount-badge font-mono">{{ finalAmount() | number }} VNĐ</div>
            <button class="btn btn-primary btn-confirm-pay" (click)="simulatePaid()">
              Mở Cổng Thanh Toán VNPay Sandbox →
            </button>
          </div>

          <!-- MOMO VIEW -->
          <div class="momo-box" *ngIf="selectedMethod() === 'MOMO'">
            <div class="momo-logo-badge">MOMO E-WALLET</div>
            <p>Quét mã bằng ứng dụng Ví điện tử MoMo để hoàn tất thanh toán tức thì.</p>
            <div class="amount-badge font-mono">{{ finalAmount() | number }} VNĐ</div>
            <button class="btn btn-primary btn-confirm-pay" (click)="simulatePaid()">
              Xác Nhận Thanh Toán Bằng MoMo →
            </button>
          </div>
        </div>
      </div>

      <!-- SUCCESS MODAL SCREEN -->
      <div class="payment-success-screen" *ngIf="isSuccess()">
        <div class="success-card">
          <div class="success-icon-bubble">✓</div>
          <h2>THANH TOÁN THÀNH CÔNG!</h2>
          <p class="success-msg">
            Chúc mừng bạn đã gia hạn thành công gói <strong>{{ currentPackage()?.name }}</strong>!
          </p>

          <div class="receipt-box font-mono">
            <div class="r-row"><span>MÃ HÓA ĐƠN:</span> <strong class="text-cyan">{{ successInvoice()?.invoiceCode }}</strong></div>
            <div class="r-row"><span>SỐ TIỀN ĐÃ THANH TOÁN:</span> <strong class="text-primary">{{ successInvoice()?.finalAmount | number }} đ</strong></div>
            <div class="r-row"><span>MÃ GIAO DỊCH NAPAS:</span> <strong>{{ successInvoice()?.transactionRef }}</strong></div>
            <div class="r-row"><span>THỜI HẠN GÓI MỚI:</span> <strong class="text-amber">{{ newExpiryDate() }}</strong></div>
          </div>

          <div class="success-actions">
            <button routerLink="/portal/dashboard" class="btn btn-primary">
              Về Trang Tổng Quan Hội Viên
            </button>
            <button routerLink="/portal/my-qr" class="btn btn-outline">
              Xem Thẻ & Mã QR Check-in
            </button>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .online-payment-page {
      display: flex;
      flex-direction: column;
      gap: 20px;
    }
    .page-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 16px;
    }
    .page-header h2 { font-size: 1.5rem; }
    .subtitle { font-size: 0.85rem; color: #94a3b8; }
    .secure-badge {
      font-size: 0.72rem;
      color: #22c55e;
      font-weight: 800;
      background: rgba(34, 197, 94, 0.12);
      border: 1px solid rgba(34, 197, 94, 0.3);
      padding: 6px 12px;
      border-radius: 9999px;
    }

    .payment-grid {
      display: grid;
      grid-template-columns: 1.1fr 1fr;
      gap: 20px;
    }
    @media (max-width: 1024px) {
      .payment-grid { grid-template-columns: 1fr; }
    }

    .packages-list {
      display: flex;
      flex-direction: column;
      gap: 10px;
      margin-bottom: 20px;
    }
    .pkg-select-card {
      display: flex;
      align-items: center;
      gap: 14px;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 12px;
      padding: 14px 16px;
      cursor: pointer;
      transition: all 0.2s;
    }
    .pkg-select-card:hover { border-color: rgba(34, 197, 94, 0.3); }
    .pkg-select-card.selected {
      border-color: #22c55e;
      background: rgba(34, 197, 94, 0.08);
    }
    .pkg-info { flex: 1; }
    .pkg-info strong { display: block; font-size: 0.92rem; margin-bottom: 2px; }
    .pkg-info p { font-size: 0.75rem; color: #94a3b8; margin-bottom: 6px; }
    .pkg-perks { display: flex; gap: 8px; font-size: 0.7rem; color: #22c55e; }
    .pkg-price { text-align: right; }
    .pkg-price strong { display: block; font-size: 1.1rem; }
    .orig { font-size: 0.75rem; color: #64748b; text-decoration: line-through; }

    .promo-box {
      background: #131b2e;
      padding: 16px;
      border-radius: 12px;
    }
    .promo-input-row {
      display: flex;
      gap: 10px;
      margin-bottom: 6px;
    }

    /* Gateway */
    .gateway-tabs {
      display: flex;
      gap: 8px;
      margin-bottom: 18px;
    }
    .gateway-tabs button {
      flex: 1;
      padding: 10px;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      color: #94a3b8;
      border-radius: 8px;
      font-size: 0.85rem;
      font-weight: 700;
      cursor: pointer;
    }
    .gateway-tabs button.active {
      background: #22c55e;
      color: #060e20;
      border-color: #22c55e;
    }

    .vietqr-box {
      display: flex;
      flex-direction: column;
      gap: 16px;
      align-items: center;
    }
    .qr-container {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;
    }
    .vietqr-canvas {
      width: 240px;
      height: 240px;
      background: #fff;
      border-radius: 12px;
      padding: 8px;
      box-shadow: 0 10px 25px rgba(0, 0, 0, 0.5);
    }
    .qr-scan-hint {
      font-size: 0.75rem;
      color: #22c55e;
      font-weight: 600;
    }

    .transfer-info-card {
      width: 100%;
      background: #131b2e;
      border-radius: 12px;
      padding: 14px 18px;
      display: flex;
      flex-direction: column;
      gap: 10px;
      font-size: 0.82rem;
    }
    .t-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .t-row span { color: #94a3b8; }
    .copy-cell {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .btn-copy {
      background: #1c263d;
      border: 1px solid rgba(255, 255, 255, 0.1);
      color: #94a3b8;
      font-size: 0.68rem;
      padding: 2px 6px;
      border-radius: 4px;
      cursor: pointer;
    }
    .btn-copy:hover { color: #fff; border-color: #22c55e; }
    .fs-lg { font-size: 1.15rem; }
    .highlight-row {
      background: rgba(6, 182, 212, 0.08);
      padding: 6px 10px;
      border-radius: 6px;
      border: 1px solid rgba(6, 182, 212, 0.2);
    }

    .btn-confirm-pay {
      width: 100%;
      padding: 14px;
      font-size: 1rem;
    }
    .auto-note {
      font-size: 0.72rem;
      color: #64748b;
      text-align: center;
    }

    .vnpay-box, .momo-box {
      text-align: center;
      padding: 40px 20px;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 16px;
    }
    .vnpay-logo-badge {
      font-weight: 800;
      font-size: 1.4rem;
      color: #3b82f6;
      letter-spacing: 0.08em;
    }
    .momo-logo-badge {
      font-weight: 800;
      font-size: 1.4rem;
      color: #ec4899;
      letter-spacing: 0.08em;
    }
    .amount-badge {
      font-size: 1.8rem;
      color: #22c55e;
      font-weight: 800;
    }

    /* Success */
    .payment-success-screen {
      display: flex;
      justify-content: center;
      padding: 30px 0;
    }
    .success-card {
      background: #0b1326;
      border: 1px solid rgba(34, 197, 94, 0.4);
      border-radius: 20px;
      padding: 36px 32px;
      text-align: center;
      max-width: 540px;
      width: 100%;
      box-shadow: 0 25px 60px rgba(0, 0, 0, 0.7);
    }
    .success-icon-bubble {
      width: 64px;
      height: 64px;
      background: #22c55e;
      color: #060e20;
      font-size: 2rem;
      font-weight: 800;
      border-radius: 50%;
      display: flex;
      align-items: center;
      justify-content: center;
      margin: 0 auto 16px;
      box-shadow: 0 0 25px rgba(34, 197, 94, 0.4);
    }
    .success-card h2 { font-size: 1.5rem; margin-bottom: 6px; }
    .success-msg { font-size: 0.9rem; color: #cbd5e1; margin-bottom: 24px; }
    .receipt-box {
      background: #131b2e;
      border-radius: 12px;
      padding: 16px;
      text-align: left;
      display: flex;
      flex-direction: column;
      gap: 10px;
      font-size: 0.82rem;
      margin-bottom: 24px;
    }
    .r-row { display: flex; justify-content: space-between; }
    .r-row span { color: #64748b; }
    .success-actions {
      display: flex;
      gap: 12px;
      justify-content: center;
    }
  `]
})
export class MemberPaymentComponent {
  gymData = inject(GymDataService);
  auth = inject(AuthService);
  toast = inject(ToastService);
  router = inject(Router);

  selectedPackageId = signal<string>('PKG-03');
  selectedMethod = signal<'VIETQR' | 'VNPAY' | 'MOMO'>('VIETQR');
  voucherCode = '';
  discount = signal<number>(0);

  isSuccess = signal(false);
  successInvoice = signal<Invoice | null>(null);
  newExpiryDate = signal<string>('');

  transferCode = signal<string>('APX-PAY-' + Math.floor(1000 + Math.random() * 9000));
  countdownSeconds = signal<number>(600); // 10 minutes

  constructor() {
    setInterval(() => {
      if (this.countdownSeconds() > 0) {
        this.countdownSeconds.update(s => s - 1);
      }
    }, 1000);
  }

  currentMember = computed(() => {
    const usr = this.auth.currentUser();
    if (usr?.memberId) {
      return this.gymData.members().find(m => m.id === usr.memberId) || this.gymData.members()[0];
    }
    return this.gymData.members()[0];
  });

  currentPackage = computed(() => {
    return this.gymData.packages().find(p => p.id === this.selectedPackageId());
  });

  finalAmount = computed(() => {
    const base = this.currentPackage()?.price || 0;
    return Math.max(0, base - this.discount());
  });

  countdownText = computed(() => {
    const min = Math.floor(this.countdownSeconds() / 60);
    const sec = this.countdownSeconds() % 60;
    return `${min.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}`;
  });

  vietQrUrl = computed(() => {
    const amount = this.finalAmount();
    const info = this.transferCode();
    return `https://img.vietqr.io/image/970415-108876543210-compact2.png?amount=${amount}&addInfo=${info}&accountName=APEX%20GYM%20FITNESS`;
  });

  applyVoucher() {
    if (this.voucherCode.trim().toUpperCase() === 'APEX2026') {
      this.discount.set(500000);
      this.toast.success('Mã giảm giá hợp lệ', 'Đã giảm 500.000 VNĐ vào tổng đơn hàng!');
    } else {
      this.toast.error('Không hợp lệ', 'Mã giảm giá không tồn tại hoặc đã hết hạn.');
    }
  }

  copyText(text: string, label: string) {
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      navigator.clipboard.writeText(text);
      this.toast.info('Đã sao chép', `Đã chép ${label} vào bộ nhớ tạm!`);
    }
  }

  simulatePaid() {
    const mem = this.currentMember();
    const pkg = this.currentPackage();
    if (!mem || !pkg) return;

    // Issue invoice
    const inv = this.gymData.createInvoice({
      memberId: mem.id,
      memberName: mem.fullName,
      memberPhone: mem.phone,
      packageId: pkg.id,
      packageName: pkg.name,
      amount: pkg.price,
      discount: this.discount(),
      finalAmount: this.finalAmount(),
      paymentMethod: this.selectedMethod(),
      status: 'PAID',
      cashierName: 'Hệ Thống Banking API 24/7',
      notes: `Thanh toán trực tuyến mã chuyển khoản ${this.transferCode()}`,
      transactionRef: 'NAPAS-' + Math.floor(10000000 + Math.random() * 90000000)
    });

    // Renew member
    this.gymData.renewMemberPackage(mem.id, pkg.id, pkg.durationMonths);

    // Calculate new expiry
    const curExp = new Date(mem.expiryDate > new Date().toISOString() ? mem.expiryDate : new Date());
    curExp.setMonth(curExp.getMonth() + pkg.durationMonths);
    const dateStr = curExp.toISOString().split('T')[0];

    this.newExpiryDate.set(dateStr);
    this.successInvoice.set(inv);
    this.isSuccess.set(true);

    this.toast.success('Thanh toán hoàn tất', `Gói ${pkg.name} đã được kích hoạt thành công!`);
  }
}
