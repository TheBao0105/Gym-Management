import { Component, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { Member, GymPackage } from '../../../core/models/gym.model';

@Component({
  selector: 'app-member-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="members-page">
      <!-- HEADER -->
      <div class="page-header">
        <div>
          <h2>Quản Lý Hội Viên Apex</h2>
          <p class="subtitle">Danh sách hội viên, thời hạn gói tập, buổi PT và hồ sơ InBody</p>
        </div>
        <button class="btn btn-primary" (click)="openAddModal()">
          + Thêm Hội Viên Mới
        </button>
      </div>

      <!-- FILTER & SEARCH BAR -->
      <div class="filters-panel">
        <div class="search-box">
          <input 
            type="text" 
            [(ngModel)]="searchQuery" 
            placeholder="Tìm theo tên, SĐT (#APX-8821), email..." 
          />
        </div>

        <div class="status-tabs">
          <button 
            [class.active]="selectedStatus() === 'ALL'" 
            (click)="selectedStatus.set('ALL')"
          >
            Tất cả ({{ gymData.members().length }})
          </button>
          <button 
            [class.active]="selectedStatus() === 'ACTIVE'" 
            (click)="selectedStatus.set('ACTIVE')"
          >
            Đang hoạt động ({{ countActive() }})
          </button>
          <button 
            [class.active]="selectedStatus() === 'EXPIRED'" 
            (click)="selectedStatus.set('EXPIRED')"
          >
            Hết hạn ({{ countExpired() }})
          </button>
          <button 
            [class.active]="selectedStatus() === 'FROZEN'" 
            (click)="selectedStatus.set('FROZEN')"
          >
            Đang bảo lưu ({{ countFrozen() }})
          </button>
        </div>
      </div>

      <!-- MEMBERS TABLE -->
      <div class="data-table-container">
        <table class="data-table">
          <thead>
            <tr>
              <th>HỘI VIÊN</th>
              <th>MÃ THẺ</th>
              <th>SỐ ĐIỆN THOẠI</th>
              <th>GÓI ĐANG DÙNG</th>
              <th>HẠN DÙNG</th>
              <th>BUỔI PT</th>
              <th>TRẠNG THÁI</th>
              <th style="text-align: right;">THAO TÁC</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngFor="let m of filteredMembers()">
              <td>
                <div class="member-cell">
                  <div class="member-avatar">{{ m.avatar }}</div>
                  <div>
                    <strong>{{ m.fullName }}</strong>
                    <small>{{ m.email }}</small>
                  </div>
                </div>
              </td>
              <td><span class="font-mono text-cyan">{{ m.code }}</span></td>
              <td class="font-mono">{{ m.phone }}</td>
              <td>
                <span class="package-pill">{{ m.packageName }}</span>
              </td>
              <td class="font-mono" [class.text-amber]="m.status === 'EXPIRED'">
                {{ m.expiryDate }}
              </td>
              <td>
                <span class="pt-count" [class.has-pt]="m.remainingPtSessions > 0">
                  {{ m.remainingPtSessions }} Buổi
                </span>
              </td>
              <td>
                <span 
                  class="badge"
                  [ngClass]="{
                    'badge-success': m.status === 'ACTIVE',
                    'badge-danger': m.status === 'EXPIRED',
                    'badge-warning': m.status === 'FROZEN'
                  }"
                >
                  {{ m.status === 'ACTIVE' ? 'Hoạt động' : (m.status === 'EXPIRED' ? 'Hết hạn' : 'Bảo lưu') }}
                </span>
              </td>
              <td style="text-align: right;">
                <div class="action-btns">
                  <button class="btn-icon" (click)="viewMemberDetails(m)" title="Xem hồ sơ & Thẻ QR">👁️</button>
                  <button class="btn-icon" (click)="openRenewModal(m)" title="Gia hạn gói tập">⚡</button>
                  <button class="btn-icon" (click)="toggleFreeze(m)" title="Bảo lưu / Mở khóa thẻ">
                    {{ m.status === 'FROZEN' ? '🔓' : '❄️' }}
                  </button>
                  <button class="btn-icon text-red" (click)="deleteMember(m)" title="Xóa">🗑️</button>
                </div>
              </td>
            </tr>
            <tr *ngIf="filteredMembers().length === 0">
              <td colspan="8" style="text-align: center; padding: 40px; color: #64748b;">
                Không tìm thấy hội viên nào khớp với tìm kiếm.
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- MODAL: ADD MEMBER -->
      <div class="modal-backdrop" *ngIf="showAddModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Thêm Hội Viên Mới</h3>
            <button class="btn-icon" (click)="showAddModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="saveNewMember()">
              <div class="form-group">
                <label class="form-label">Họ và tên *</label>
                <input type="text" class="form-control" [(ngModel)]="newForm.fullName" name="fullName" required placeholder="Nguyễn Văn A" />
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Số điện thoại *</label>
                  <input type="tel" class="form-control" [(ngModel)]="newForm.phone" name="phone" required placeholder="0901234567" />
                </div>
                <div class="form-group">
                  <label class="form-label">Email</label>
                  <input type="email" class="form-control" [(ngModel)]="newForm.email" name="email" placeholder="example@gmail.com" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Giới tính</label>
                  <select class="form-control" [(ngModel)]="newForm.gender" name="gender">
                    <option value="NAM">Nam</option>
                    <option value="NU">Nữ</option>
                    <option value="KHAC">Khác</option>
                  </select>
                </div>
                <div class="form-group">
                  <label class="form-label">Gói tập đăng ký *</label>
                  <select class="form-control" [(ngModel)]="newForm.packageId" name="packageId">
                    <option *ngFor="let p of gymData.packages()" [value]="p.id">
                      {{ p.name }} ({{ p.durationMonths }} Tháng - {{ p.price | number }}đ)
                    </option>
                  </select>
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Chiều cao (cm)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.heightCm" name="heightCm" />
                </div>
                <div class="form-group">
                  <label class="form-label">Cân nặng (kg)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.weightKg" name="weightKg" />
                </div>
              </div>

              <div class="form-group">
                <label class="form-label">Ghi chú mục tiêu / Tiền sử chấn thương</label>
                <textarea class="form-control" rows="2" [(ngModel)]="newForm.notes" name="notes" placeholder="Mục tiêu tăng cơ, giảm mỡ, v.v."></textarea>
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showAddModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Lưu Hội Viên Mới</button>
              </div>
            </form>
          </div>
        </div>
      </div>

      <!-- MODAL: RENEW MEMBERSHIP -->
      <div class="modal-backdrop" *ngIf="showRenewModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Gia Hạn Gói Tập - {{ selectedMember()?.fullName }}</h3>
            <button class="btn-icon" (click)="showRenewModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <p style="margin-bottom: 16px; font-size: 0.88rem; color: #94a3b8;">
              Mã thẻ: <strong class="text-cyan">{{ selectedMember()?.code }}</strong> • 
              Hạn hiện tại: <strong class="text-amber">{{ selectedMember()?.expiryDate }}</strong>
            </p>

            <div class="form-group">
              <label class="form-label">Chọn gói tập gia hạn:</label>
              <select class="form-control" [(ngModel)]="renewPkgId">
                <option *ngFor="let p of gymData.packages()" [value]="p.id">
                  {{ p.name }} • {{ p.durationMonths }} Tháng • {{ p.price | number }}đ
                </option>
              </select>
            </div>

            <div class="modal-footer">
              <button class="btn btn-secondary" (click)="showRenewModal.set(false)">Đóng</button>
              <button class="btn btn-primary" (click)="confirmRenew()">Xác Nhận Gia Hạn</button>
            </div>
          </div>
        </div>
      </div>

      <!-- MODAL: MEMBER DETAILS & DIGITAL QR -->
      <div class="modal-backdrop" *ngIf="showDetailModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Hồ Sơ Hội Viên & Thẻ QR</h3>
            <button class="btn-icon" (click)="showDetailModal.set(false)">✕</button>
          </div>
          <div class="modal-body" *ngIf="selectedMember() as m">
            <!-- Digital Member Card View -->
            <div class="digital-card">
              <div class="card-top">
                <div class="card-brand">APEX GYM ATHLETICS</div>
                <span class="card-tier">{{ m.packageType }} PASS</span>
              </div>
              <div class="card-qr-box">
                <div class="qr-mock">
                  <div class="qr-pattern"></div>
                  <span class="qr-code-text">{{ m.code }}</span>
                </div>
              </div>
              <div class="card-bottom">
                <div>
                  <div class="card-holder">{{ m.fullName }}</div>
                  <div class="card-meta font-mono">HẠN: {{ m.expiryDate }}</div>
                </div>
                <div class="pt-tag">{{ m.remainingPtSessions }} PT SESSIONS</div>
              </div>
            </div>

            <!-- InBody Stats Grid -->
            <div class="inbody-stats-box">
              <h4>Chỉ Số Thể Hình InBody Gần Nhất</h4>
              <div class="inbody-grid">
                <div class="ib-item">
                  <span>CHIỀU CAO</span>
                  <strong>{{ m.heightCm }} cm</strong>
                </div>
                <div class="ib-item">
                  <span>CÂN NẶNG</span>
                  <strong>{{ m.weightKg }} kg</strong>
                </div>
                <div class="ib-item">
                  <span>CHỈ SỐ BMI</span>
                  <strong class="text-primary">{{ m.bmi }}</strong>
                </div>
                <div class="ib-item">
                  <span>MỠ CƠ THỂ (%)</span>
                  <strong class="text-cyan">{{ m.bodyFatPct }}%</strong>
                </div>
              </div>
            </div>

            <p style="font-size: 0.82rem; color: #94a3b8; margin-top: 14px;">
              <strong>Ghi chú:</strong> {{ m.notes || 'Không có ghi chú thêm.' }}
            </p>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .members-page {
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

    .filters-panel {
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

    .status-tabs {
      display: flex;
      gap: 6px;
      background: #131b2e;
      padding: 4px;
      border-radius: 8px;
    }
    .status-tabs button {
      background: transparent;
      border: none;
      color: #94a3b8;
      padding: 6px 12px;
      border-radius: 6px;
      font-size: 0.78rem;
      font-weight: 700;
      cursor: pointer;
      transition: all 0.2s;
    }
    .status-tabs button.active {
      background: #22c55e;
      color: #060e20;
    }

    .member-cell {
      display: flex;
      align-items: center;
      gap: 12px;
    }
    .member-avatar {
      width: 34px;
      height: 34px;
      border-radius: 8px;
      background: rgba(34, 197, 94, 0.2);
      color: #22c55e;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.8rem;
    }
    .member-cell strong {
      display: block;
      font-size: 0.88rem;
    }
    .member-cell small {
      font-size: 0.72rem;
      color: #64748b;
    }

    .package-pill {
      font-size: 0.78rem;
      color: #f1f5f9;
      background: #131b2e;
      padding: 4px 8px;
      border-radius: 6px;
      border: 1px solid rgba(255, 255, 255, 0.08);
    }
    .pt-count {
      font-size: 0.82rem;
      color: #64748b;
    }
    .pt-count.has-pt {
      color: #06b6d4;
      font-weight: 700;
    }

    .action-btns {
      display: flex;
      align-items: center;
      justify-content: flex-end;
      gap: 6px;
    }

    /* Form Rows */
    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }

    /* Digital Card in Modal */
    .digital-card {
      background: linear-gradient(135deg, #0f182c 0%, #162544 100%);
      border: 1px solid rgba(34, 197, 94, 0.3);
      border-radius: 16px;
      padding: 20px;
      box-shadow: 0 10px 30px rgba(0, 0, 0, 0.5);
      margin-bottom: 20px;
    }
    .card-top {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 16px;
    }
    .card-brand {
      font-weight: 800;
      letter-spacing: 0.1em;
      font-size: 0.85rem;
      color: #22c55e;
    }
    .card-tier {
      font-size: 0.7rem;
      font-weight: 800;
      background: rgba(34, 197, 94, 0.2);
      color: #22c55e;
      padding: 3px 8px;
      border-radius: 4px;
    }
    .card-qr-box {
      display: flex;
      justify-content: center;
      margin: 10px 0 16px;
    }
    .qr-mock {
      background: #fff;
      color: #000;
      padding: 12px;
      border-radius: 10px;
      text-align: center;
    }
    .qr-pattern {
      width: 110px;
      height: 110px;
      background: repeating-linear-gradient(45deg, #000, #000 5px, #fff 5px, #fff 10px);
      margin: 0 auto 6px;
      border-radius: 4px;
    }
    .qr-code-text {
      font-family: var(--font-mono);
      font-weight: 800;
      font-size: 0.75rem;
      color: #000;
    }
    .card-bottom {
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
    }
    .card-holder {
      font-weight: 800;
      font-size: 1.1rem;
    }
    .card-meta {
      font-size: 0.75rem;
      color: #94a3b8;
    }
    .pt-tag {
      font-size: 0.75rem;
      color: #06b6d4;
      font-weight: 800;
    }

    /* Inbody */
    .inbody-stats-box h4 {
      font-size: 0.88rem;
      margin-bottom: 10px;
      color: #cbd5e1;
    }
    .inbody-grid {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 10px;
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 10px;
      padding: 12px;
    }
    .ib-item span {
      display: block;
      font-size: 0.65rem;
      color: #64748b;
      font-weight: 700;
    }
    .ib-item strong {
      font-size: 0.95rem;
    }
  `]
})
export class MemberManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  searchQuery = '';
  selectedStatus = signal<'ALL' | 'ACTIVE' | 'EXPIRED' | 'FROZEN'>('ALL');

  showAddModal = signal(false);
  showRenewModal = signal(false);
  showDetailModal = signal(false);
  selectedMember = signal<Member | null>(null);

  renewPkgId = 'PKG-03';

  newForm = {
    fullName: '',
    phone: '',
    email: '',
    gender: 'NAM' as 'NAM' | 'NU' | 'KHAC',
    packageId: 'PKG-03',
    heightCm: 172,
    weightKg: 68,
    notes: ''
  };

  countActive = computed(() => this.gymData.members().filter(m => m.status === 'ACTIVE').length);
  countExpired = computed(() => this.gymData.members().filter(m => m.status === 'EXPIRED').length);
  countFrozen = computed(() => this.gymData.members().filter(m => m.status === 'FROZEN').length);

  filteredMembers = computed(() => {
    let list = this.gymData.members();

    if (this.selectedStatus() !== 'ALL') {
      list = list.filter(m => m.status === this.selectedStatus());
    }

    if (this.searchQuery.trim()) {
      const q = this.searchQuery.toLowerCase();
      list = list.filter(m => 
        m.fullName.toLowerCase().includes(q) ||
        m.code.toLowerCase().includes(q) ||
        m.phone.includes(q) ||
        m.email.toLowerCase().includes(q)
      );
    }

    return list;
  });

  openAddModal() {
    this.showAddModal.set(true);
  }

  saveNewMember() {
    if (!this.newForm.fullName || !this.newForm.phone) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng nhập họ tên và số điện thoại!');
      return;
    }

    const pkg = this.gymData.packages().find(p => p.id === this.newForm.packageId) || this.gymData.packages()[0];
    const initials = this.newForm.fullName.split(' ').map(n => n[0]).join('').slice(0, 2).toUpperCase();

    const expDate = new Date();
    expDate.setMonth(expDate.getMonth() + (pkg?.durationMonths || 3));

    const bmiVal = Number((this.newForm.weightKg / Math.pow(this.newForm.heightCm / 100, 2)).toFixed(1));

    this.gymData.addMember({
      fullName: this.newForm.fullName,
      email: this.newForm.email || `${this.newForm.phone}@apex.gym`,
      phone: this.newForm.phone,
      gender: this.newForm.gender,
      dob: '1998-01-01',
      address: 'TP. Hồ Chí Minh',
      packageId: pkg.id,
      packageName: pkg.name,
      packageType: pkg.category,
      startDate: new Date().toISOString().split('T')[0],
      expiryDate: expDate.toISOString().split('T')[0],
      remainingPtSessions: pkg.ptSessionsIncluded,
      status: 'ACTIVE',
      avatar: initials,
      emergencyContact: 'Người thân',
      emergencyPhone: this.newForm.phone,
      heightCm: this.newForm.heightCm,
      weightKg: this.newForm.weightKg,
      bmi: bmiVal,
      bodyFatPct: 18.5,
      muscleMassKg: 32.0,
      notes: this.newForm.notes
    });

    this.toast.success('Thành công', `Đã thêm hội viên mới: ${this.newForm.fullName}`);
    this.showAddModal.set(false);
  }

  openRenewModal(m: Member) {
    this.selectedMember.set(m);
    this.showRenewModal.set(true);
  }

  confirmRenew() {
    const mem = this.selectedMember();
    if (!mem) return;
    const pkg = this.gymData.packages().find(p => p.id === this.renewPkgId);
    if (!pkg) return;

    this.gymData.renewMemberPackage(mem.id, pkg.id, pkg.durationMonths);
    this.toast.success('Gia hạn thành công', `Đã gia hạn gói ${pkg.name} cho hội viên ${mem.fullName}!`);
    this.showRenewModal.set(false);
  }

  viewMemberDetails(m: Member) {
    this.selectedMember.set(m);
    this.showDetailModal.set(true);
  }

  toggleFreeze(m: Member) {
    this.gymData.freezeMemberCard(m.id);
    const newStatus = m.status === 'FROZEN' ? 'Đã kích hoạt lại' : 'Đã tạm đóng băng/bảo lưu';
    this.toast.info('Trạng thái thẻ', `${newStatus} thẻ của hội viên ${m.fullName}`);
  }

  deleteMember(m: Member) {
    if (confirm(`Bạn có chắc chắn muốn xóa hội viên "${m.fullName}"?`)) {
      this.gymData.deleteMember(m.id);
      this.toast.success('Đã xóa', `Hội viên ${m.fullName} đã được xóa khỏi hệ thống.`);
    }
  }
}
