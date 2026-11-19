import { Component, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { Invoice } from '../../../core/models/gym.model';

@Component({
  selector: 'app-payment-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="payments-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Thanh Toán & Hóa Đơn Dịch Vụ</h2>
          <p class="subtitle">Theo dõi nguồn thu bán gói tập, gói PT 1-1, giao dịch cổng thanh toán và VietQR</p>
        </div>
        <button class="btn btn-primary" (click)="openCreateModal()">
          + Lập Hóa Đơn / Bán Gói
        </button>
      </div>

      <!-- METRICS ROW -->
      <div class="metrics-row">
        <div class="metric-card">
          <span>TỔNG DOANH THU ĐÃ THU</span>
          <strong class="font-mono text-primary">{{ gymData.totalRevenue() | number }} đ</strong>
        </div>
        <div class="metric-card">
          <span>HÓA ĐƠN CHỜ THANH TOÁN</span>
          <strong class="font-mono text-amber">{{ countPending() }} Hóa đơn</strong>
        </div>
        <div class="metric-card">
          <span>CỔNG VIETQR 24/7</span>
          <strong class="text-cyan">HOẠT ĐỘNG BÌNH THƯỜNG</strong>
        </div>
      </div>

      <!-- FILTERS -->
      <div class="filters-bar">
        <div class="search-box">
          <input 
            type="text" 
            [(ngModel)]="searchQuery" 
            placeholder="Tìm theo mã HĐ (#INV-2026), hội viên, SĐT..." 
          />
        </div>

        <div class="method-tabs">
          <button [class.active]="methodFilter() === 'ALL'" (click)="methodFilter.set('ALL')">Tất cả</button>
          <button [class.active]="methodFilter() === 'VIETQR'" (click)="methodFilter.set('VIETQR')">VietQR</button>
          <button [class.active]="methodFilter() === 'VNPAY'" (click)="methodFilter.set('VNPAY')">VNPay</button>
          <button [class.active]="methodFilter() === 'POS_CARD'" (click)="methodFilter.set('POS_CARD')">Quẹt POS</button>
          <button [class.active]="methodFilter() === 'CASH'" (click)="methodFilter.set('CASH')">Tiền mặt</button>
        </div>
      </div>

      <!-- INVOICES TABLE -->
      <div class="data-table-container">
        <table class="data-table">
          <thead>
            <tr>
              <th>MÃ HÓA ĐƠN</th>
              <th>HỘI VIÊN</th>
              <th>GÓI DỊCH VỤ</th>
              <th>SỐ TIỀN</th>
              <th>PHƯƠNG THỨC</th>
              <th>TRẠNG THÁI</th>
              <th>NGÀY TẠO</th>
              <th style="text-align: right;">THAO TÁC</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngFor="let inv of filteredInvoices()">
              <td><span class="font-mono text-cyan">{{ inv.invoiceCode }}</span></td>
              <td>
                <div class="member-meta">
                  <strong>{{ inv.memberName }}</strong>
                  <small class="font-mono">{{ inv.memberPhone }}</small>
                </div>
              </td>
              <td>{{ inv.packageName }}</td>
              <td>
                <strong class="font-mono text-primary">{{ inv.finalAmount | number }} đ</strong>
                <small *ngIf="inv.discount > 0" class="discount-tag">(-{{ inv.discount | number }}đ)</small>
              </td>
              <td>
                <span 
                  class="badge"
                  [ngClass]="{
                    'badge-info': inv.paymentMethod === 'VIETQR',
                    'badge-purple': inv.paymentMethod === 'VNPAY',
                    'badge-success': inv.paymentMethod === 'POS_CARD',
                    'badge-warning': inv.paymentMethod === 'CASH'
                  }"
                >
                  {{ inv.paymentMethod }}
                </span>
              </td>
              <td>
                <span 
                  class="badge"
                  [ngClass]="{
                    'badge-success': inv.status === 'PAID',
                    'badge-warning': inv.status === 'PENDING',
                    'badge-danger': inv.status === 'REFUNDED'
                  }"
                >
                  {{ inv.status === 'PAID' ? 'Đã thanh toán' : (inv.status === 'PENDING' ? 'Chờ thanh toán' : 'Hoàn tiền') }}
                </span>
              </td>
              <td class="font-mono text-dim">{{ inv.paymentDate }}</td>
              <td style="text-align: right;">
                <div class="actions">
                  <button class="btn-icon" (click)="viewReceipt(inv)" title="Xem phiếu thu & VietQR">📄</button>
                  <button 
                    *ngIf="inv.status === 'PENDING'" 
                    class="btn btn-primary btn-sm"
                    (click)="markPaid(inv.id)"
                    title="Xác nhận nhận tiền"
                  >
                    ✓ Đã nhận tiền
                  </button>
                </div>
              </td>
            </tr>
            <tr *ngIf="filteredInvoices().length === 0">
              <td colspan="8" style="text-align: center; padding: 40px; color: #64748b;">
                Không có hóa đơn nào khớp với tìm kiếm.
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- MODAL: CREATE INVOICE -->
      <div class="modal-backdrop" *ngIf="showCreateModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Lập Hóa Đơn Bán Gói Mới</h3>
            <button class="btn-icon" (click)="showCreateModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="saveInvoice()">
              <div class="form-group">
                <label class="form-label">Chọn Hội viên *</label>
                <select class="form-control" [(ngModel)]="newInv.memberId" name="memberId" (change)="onMemberChange()">
                  <option *ngFor="let m of gymData.members()" [value]="m.id">
                    {{ m.fullName }} ({{ m.code }} - {{ m.phone }})
                  </option>
                </select>
              </div>

              <div class="form-group">
                <label class="form-label">Chọn Gói tập / Dịch vụ *</label>
                <select class="form-control" [(ngModel)]="newInv.packageId" name="packageId" (change)="onPackageChange()">
                  <option *ngFor="let p of gymData.packages()" [value]="p.id">
                    {{ p.name }} • {{ p.durationMonths }} Tháng • {{ p.price | number }}đ
                  </option>
                </select>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Số tiền gốc (VNĐ)</label>
                  <input type="number" class="form-control font-mono" [(ngModel)]="newInv.amount" name="amount" readonly />
                </div>
                <div class="form-group">
                  <label class="form-label">Chiết khấu / Giảm giá (VNĐ)</label>
                  <input type="number" class="form-control font-mono" [(ngModel)]="newInv.discount" name="discount" />
                </div>
              </div>

              <div class="form-group">
                <label class="form-label">Phương thức thanh toán</label>
                <select class="form-control" [(ngModel)]="newInv.paymentMethod" name="paymentMethod">
                  <option value="VIETQR">Chuyển khoản VietQR (NAPAS 24/7)</option>
                  <option value="VNPAY">Cổng thanh toán VNPay QR</option>
                  <option value="POS_CARD">Quẹt thẻ ngân hàng POS tại quầy</option>
                  <option value="CASH">Tiền mặt</option>
                </select>
              </div>

              <div class="form-group">
                <label class="form-label">Ghi chú giao dịch</label>
                <input type="text" class="form-control" [(ngModel)]="newInv.notes" name="notes" placeholder="Thu ngân bán gói tại quầy" />
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showCreateModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Tạo Hóa Đơn</button>
              </div>
            </form>
          </div>
        </div>
      </div>

      <!-- MODAL: RECEIPT VIEW WITH VIETQR -->
      <div class="modal-backdrop" *ngIf="showReceiptModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Phiếu Thu & Mã VietQR</h3>
            <button class="btn-icon" (click)="showReceiptModal.set(false)">✕</button>
          </div>
          <div class="modal-body" *ngIf="selectedInvoice() as inv">
            <!-- Printable Receipt Card -->
            <div class="receipt-paper">
              <div class="receipt-header">
                <h2>APEX GYM ATHLETICS</h2>
                <p>Apex Center Flagship Q.1, TP.HCM • Hotline: 1900 8821</p>
                <div class="receipt-divider"></div>
                <h3>PHIẾU THU THANH TOÁN DỊCH VỤ</h3>
                <span class="font-mono r-code">{{ inv.invoiceCode }}</span>
              </div>

              <div class="receipt-info-grid">
                <div><span>Khách hàng:</span> <strong>{{ inv.memberName }}</strong></div>
                <div><span>Số điện thoại:</span> <strong class="font-mono">{{ inv.memberPhone }}</strong></div>
                <div><span>Dịch vụ / Gói:</span> <strong>{{ inv.packageName }}</strong></div>
                <div><span>Ngày giao dịch:</span> <strong class="font-mono">{{ inv.paymentDate }}</strong></div>
                <div><span>Thu ngân:</span> <strong>{{ inv.cashierName }}</strong></div>
                <div><span>Phương thức:</span> <strong class="text-cyan">{{ inv.paymentMethod }}</strong></div>
              </div>

              <div class="receipt-divider"></div>

              <div class="receipt-amount-row">
                <span>TỔNG TIỀN THANH TOÁN:</span>
                <strong class="font-mono text-primary">{{ inv.finalAmount | number }} VNĐ</strong>
              </div>

              <!-- VIETQR EMBEDDED IF VIETQR METHOD -->
              <div class="vietqr-embed-box">
                <div class="qr-img-wrapper">
                  <!-- Generating dynamic VietQR API image -->
                  <img 
                    [src]="'https://img.vietqr.io/image/970415-108876543210-compact2.png?amount=' + inv.finalAmount + '&addInfo=' + inv.invoiceCode + '&accountName=APEX%20GYM%20FITNESS'" 
                    alt="Mã VietQR"
                    class="vietqr-img"
                  />
                </div>
                <div class="bank-details">
                  <div class="b-row"><span>Ngân hàng:</span> <strong>VietinBank (ICB)</strong></div>
                  <div class="b-row"><span>Số tài khoản:</span> <strong class="font-mono">108876543210</strong></div>
                  <div class="b-row"><span>Chủ tài khoản:</span> <strong>APEX GYM FITNESS OS</strong></div>
                  <div class="b-row"><span>Nội dung CK:</span> <strong class="font-mono text-cyan">{{ inv.invoiceCode }}</strong></div>
                </div>
              </div>

              <div class="receipt-status-stamp" [class.paid]="inv.status === 'PAID'">
                {{ inv.status === 'PAID' ? '✓ ĐÃ THANH TOÁN' : '⏳ CHỜ THANH TOÁN' }}
              </div>
            </div>

            <div class="modal-footer" style="margin-top: 16px;">
              <button class="btn btn-secondary" (click)="showReceiptModal.set(false)">Đóng</button>
              <button class="btn btn-outline" (click)="toast.info('In hóa đơn', 'Đã gửi lệnh in đến máy in hóa đơn POS!')">
                🖨️ In Phiếu Thu
              </button>
              <button 
                *ngIf="inv.status === 'PENDING'" 
                class="btn btn-primary"
                (click)="markPaid(inv.id)"
              >
                Xác Nhận Đã Nhận Tiền
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .payments-page {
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
    .subtitle {
      font-size: 0.85rem;
      color: #94a3b8;
    }

    .metrics-row {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 16px;
    }
    .metric-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 12px;
      padding: 16px 20px;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .metric-card span {
      font-size: 0.72rem;
      font-weight: 700;
      color: #94a3b8;
      letter-spacing: 0.04em;
    }
    .metric-card strong {
      font-size: 1.4rem;
    }

    .filters-bar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 16px;
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 12px;
      padding: 12px 16px;
    }
    .search-box input {
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 8px;
      padding: 9px 14px;
      color: #f1f5f9;
      font-size: 0.85rem;
      width: 320px;
      outline: none;
    }
    .search-box input:focus {
      border-color: #22c55e;
    }

    .method-tabs {
      display: flex;
      gap: 6px;
      background: #131b2e;
      padding: 4px;
      border-radius: 8px;
    }
    .method-tabs button {
      background: transparent;
      border: none;
      color: #94a3b8;
      padding: 6px 12px;
      border-radius: 6px;
      font-size: 0.78rem;
      font-weight: 700;
      cursor: pointer;
    }
    .method-tabs button.active {
      background: #22c55e;
      color: #060e20;
    }

    .member-meta strong {
      display: block;
      font-size: 0.85rem;
    }
    .member-meta small {
      font-size: 0.72rem;
      color: #64748b;
    }

    .discount-tag {
      display: block;
      font-size: 0.7rem;
      color: #ef4444;
    }

    .actions {
      display: flex;
      justify-content: flex-end;
      gap: 6px;
    }

    /* Receipt Paper */
    .receipt-paper {
      background: #0f182c;
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 14px;
      padding: 24px;
      position: relative;
    }
    .receipt-header {
      text-align: center;
      margin-bottom: 16px;
    }
    .receipt-header h2 {
      font-size: 1.25rem;
      color: #22c55e;
      margin-bottom: 2px;
    }
    .receipt-header p {
      font-size: 0.72rem;
      color: #94a3b8;
    }
    .receipt-header h3 {
      font-size: 0.95rem;
      margin-top: 8px;
    }
    .r-code {
      font-size: 0.78rem;
      color: #06b6d4;
    }

    .receipt-divider {
      height: 1px;
      background: dashed rgba(255, 255, 255, 0.15);
      margin: 14px 0;
    }

    .receipt-info-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
      font-size: 0.8rem;
    }
    .receipt-info-grid span {
      color: #64748b;
      margin-right: 4px;
    }

    .receipt-amount-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: 1.1rem;
      padding: 10px 0;
      border-top: 1px solid rgba(255, 255, 255, 0.1);
      border-bottom: 1px solid rgba(255, 255, 255, 0.1);
      margin-bottom: 16px;
    }

    .vietqr-embed-box {
      display: flex;
      gap: 16px;
      align-items: center;
      background: #131b2e;
      padding: 14px;
      border-radius: 10px;
    }
    .qr-img-wrapper {
      width: 120px;
      height: 120px;
      background: #fff;
      border-radius: 8px;
      padding: 4px;
      flex-shrink: 0;
    }
    .vietqr-img {
      width: 100%;
      height: 100%;
      object-fit: contain;
    }
    .bank-details {
      display: flex;
      flex-direction: column;
      gap: 4px;
      font-size: 0.78rem;
    }
    .b-row span {
      color: #64748b;
      display: inline-block;
      width: 90px;
    }

    .receipt-status-stamp {
      position: absolute;
      top: 20px;
      right: 20px;
      border: 2px solid #f59e0b;
      color: #f59e0b;
      padding: 4px 10px;
      border-radius: 6px;
      font-weight: 800;
      font-size: 0.75rem;
      letter-spacing: 0.05em;
      transform: rotate(5deg);
    }
    .receipt-status-stamp.paid {
      border-color: #22c55e;
      color: #22c55e;
    }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }
  `]
})
export class PaymentManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  searchQuery = '';
  methodFilter = signal<string>('ALL');

  showCreateModal = signal(false);
  showReceiptModal = signal(false);
  selectedInvoice = signal<Invoice | null>(null);

  newInv = {
    memberId: 'MEM-001',
    packageId: 'PKG-03',
    amount: 8900000,
    discount: 0,
    paymentMethod: 'VIETQR' as Invoice['paymentMethod'],
    notes: 'Bán gói tại quầy lễ tân'
  };

  countPending = computed(() => this.gymData.invoices().filter(i => i.status === 'PENDING').length);

  filteredInvoices = computed(() => {
    let list = this.gymData.invoices();

    if (this.methodFilter() !== 'ALL') {
      list = list.filter(i => i.paymentMethod === this.methodFilter());
    }

    if (this.searchQuery.trim()) {
      const q = this.searchQuery.toLowerCase();
      list = list.filter(i => 
        i.invoiceCode.toLowerCase().includes(q) ||
        i.memberName.toLowerCase().includes(q) ||
        i.memberPhone.includes(q)
      );
    }

    return list;
  });

  openCreateModal() {
    this.onPackageChange();
    this.showCreateModal.set(true);
  }

  onMemberChange() {
    // optional logic
  }

  onPackageChange() {
    const pkg = this.gymData.packages().find(p => p.id === this.newInv.packageId);
    if (pkg) {
      this.newInv.amount = pkg.price;
    }
  }

  saveInvoice() {
    const member = this.gymData.members().find(m => m.id === this.newInv.memberId);
    const pkg = this.gymData.packages().find(p => p.id === this.newInv.packageId);
    if (!member || !pkg) return;

    const final = Math.max(0, this.newInv.amount - this.newInv.discount);

    this.gymData.createInvoice({
      memberId: member.id,
      memberName: member.fullName,
      memberPhone: member.phone,
      packageId: pkg.id,
      packageName: pkg.name,
      amount: this.newInv.amount,
      discount: this.newInv.discount,
      finalAmount: final,
      paymentMethod: this.newInv.paymentMethod,
      status: 'PAID',
      cashierName: 'Thu Ngân Quầy',
      notes: this.newInv.notes,
      transactionRef: 'POS-' + Math.floor(100000 + Math.random() * 900000)
    });

    // Renew member
    this.gymData.renewMemberPackage(member.id, pkg.id, pkg.durationMonths);

    this.toast.success('Thành công', `Đã xuất hóa đơn ${final.toLocaleString()}đ và gia hạn gói cho ${member.fullName}!`);
    this.showCreateModal.set(false);
  }

  viewReceipt(inv: Invoice) {
    this.selectedInvoice.set(inv);
    this.showReceiptModal.set(true);
  }

  markPaid(id: string) {
    this.gymData.markInvoicePaid(id);
    this.toast.success('Thành công', 'Đã chuyển trạng thái hóa đơn thành ĐÃ THANH TOÁN!');
    const current = this.selectedInvoice();
    if (current && current.id === id) {
      this.selectedInvoice.set({ ...current, status: 'PAID' });
    }
  }
}
