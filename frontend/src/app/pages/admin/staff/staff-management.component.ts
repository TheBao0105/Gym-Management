import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { Staff } from '../../../core/models/gym.model';

@Component({
  selector: 'app-staff-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="staff-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Nhân Viên & Phân Ca Làm Việc (Admin Only)</h2>
          <p class="subtitle">Đội ngũ lễ tân, chăm sóc khách hàng, quản lý ca và kỹ thuật viên</p>
        </div>
        <button class="btn btn-primary" (click)="showAddModal.set(true)">
          + Thêm Nhân Viên Mới
        </button>
      </div>

      <!-- STAFF CARDS / TABLE -->
      <div class="data-table-container">
        <table class="data-table">
          <thead>
            <tr>
              <th>NHÂN VIÊN</th>
              <th>MÃ NV</th>
              <th>VỊ TRÍ / CHỨC DANH</th>
              <th>CA TRỰC</th>
              <th>MỨC LƯƠNG</th>
              <th>KPI DOANH SỐ THÁNG</th>
              <th>NGÀY VÀO LÀM</th>
              <th style="text-align: right;">THAO TÁC</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngFor="let s of gymData.staffList()">
              <td>
                <div class="staff-cell">
                  <div class="s-avatar">{{ s.avatar }}</div>
                  <div>
                    <strong>{{ s.fullName }}</strong>
                    <small>{{ s.email }} • {{ s.phone }}</small>
                  </div>
                </div>
              </td>
              <td><span class="font-mono text-cyan">{{ s.code }}</span></td>
              <td><strong class="text-primary">{{ s.roleTitle }}</strong></td>
              <td>
                <span class="shift-pill">{{ s.shiftDisplay }}</span>
              </td>
              <td class="font-mono">{{ s.salary | number }} đ</td>
              <td>
                <div class="kpi-cell" *ngIf="s.monthlyTarget > 0">
                  <span class="font-mono text-cyan">{{ s.achievedKpi | number }} / {{ s.monthlyTarget | number }}đ</span>
                  <div class="mini-bar">
                    <div class="fill" [style.width.%]="(s.achievedKpi / s.monthlyTarget) * 100"></div>
                  </div>
                </div>
                <span *ngIf="s.monthlyTarget === 0" class="text-dim">Không áp dụng</span>
              </td>
              <td class="font-mono text-dim">{{ s.joinedDate }}</td>
              <td style="text-align: right;">
                <div class="actions">
                  <button class="btn-icon text-red" (click)="deleteStaff(s.id)" title="Xóa nhân viên">🗑️</button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- MODAL: ADD STAFF -->
      <div class="modal-backdrop" *ngIf="showAddModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Thêm Nhân Viên Mới</h3>
            <button class="btn-icon" (click)="showAddModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="saveStaff()">
              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Họ và tên *</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.fullName" name="fullName" required placeholder="Nguyễn Văn A" />
                </div>
                <div class="form-group">
                  <label class="form-label">Mã nhân viên</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.code" name="code" placeholder="NV-05" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Email *</label>
                  <input type="email" class="form-control" [(ngModel)]="newForm.email" name="email" required placeholder="nhanvien@apex.gym" />
                </div>
                <div class="form-group">
                  <label class="form-label">Số điện thoại *</label>
                  <input type="tel" class="form-control" [(ngModel)]="newForm.phone" name="phone" required placeholder="0901234567" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Chức danh / Vị trí *</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.roleTitle" name="roleTitle" required placeholder="Lễ tân / CSKH" />
                </div>
                <div class="form-group">
                  <label class="form-label">Ca làm việc</label>
                  <select class="form-control" [(ngModel)]="newForm.shift" name="shift" (change)="onShiftChange()">
                    <option value="CA_SANG">Ca Sáng (06:00 - 14:00)</option>
                    <option value="CA_CHIEU">Ca Chiều (14:00 - 22:00)</option>
                    <option value="CA_TOI">Ca Tối (18:00 - 23:00)</option>
                    <option value="FULL_TIME">Toàn Thời Gian (08:00 - 17:00)</option>
                  </select>
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Lương cơ bản (VNĐ)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.salary" name="salary" />
                </div>
                <div class="form-group">
                  <label class="form-label">Chỉ tiêu KPI (VNĐ)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.monthlyTarget" name="monthlyTarget" />
                </div>
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showAddModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Lưu Nhân Viên</button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .staff-page {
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

    .staff-cell {
      display: flex;
      align-items: center;
      gap: 12px;
    }
    .s-avatar {
      width: 32px;
      height: 32px;
      border-radius: 8px;
      background: #3b82f6;
      color: #fff;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.75rem;
    }
    .staff-cell strong {
      display: block;
      font-size: 0.85rem;
    }
    .staff-cell small {
      font-size: 0.7rem;
      color: #64748b;
    }

    .shift-pill {
      font-size: 0.75rem;
      background: #131b2e;
      color: #f1f5f9;
      padding: 3px 8px;
      border-radius: 6px;
      border: 1px solid rgba(255, 255, 255, 0.08);
    }

    .kpi-cell {
      display: flex;
      flex-direction: column;
      gap: 4px;
      font-size: 0.75rem;
    }
    .mini-bar {
      width: 100px;
      height: 4px;
      background: #131b2e;
      border-radius: 2px;
      overflow: hidden;
    }
    .mini-bar .fill {
      height: 100%;
      background: #06b6d4;
    }

    .actions {
      display: flex;
      justify-content: flex-end;
    }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }
  `]
})
export class StaffManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  showAddModal = signal(false);

  newForm = {
    fullName: '',
    code: 'NV-' + Math.floor(10 + Math.random() * 90),
    email: '',
    phone: '',
    roleTitle: 'Chuyên Viên Lễ Tân & CSKH',
    shift: 'CA_SANG' as Staff['shift'],
    shiftDisplay: '06:00 - 14:00',
    salary: 13000000,
    monthlyTarget: 40000000
  };

  onShiftChange() {
    switch (this.newForm.shift) {
      case 'CA_SANG': this.newForm.shiftDisplay = '06:00 - 14:00'; break;
      case 'CA_CHIEU': this.newForm.shiftDisplay = '14:00 - 22:00'; break;
      case 'CA_TOI': this.newForm.shiftDisplay = '18:00 - 23:00'; break;
      case 'FULL_TIME': this.newForm.shiftDisplay = '08:00 - 17:00'; break;
    }
  }

  saveStaff() {
    if (!this.newForm.fullName || !this.newForm.email || !this.newForm.phone) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng nhập đầy đủ thông tin nhân viên!');
      return;
    }

    const initials = this.newForm.fullName.split(' ').map(n => n[0]).join('').slice(0, 2).toUpperCase();

    this.gymData.addStaff({
      code: this.newForm.code,
      fullName: this.newForm.fullName,
      email: this.newForm.email,
      phone: this.newForm.phone,
      roleTitle: this.newForm.roleTitle,
      shift: this.newForm.shift,
      shiftDisplay: this.newForm.shiftDisplay,
      salary: this.newForm.salary,
      monthlyTarget: this.newForm.monthlyTarget,
      achievedKpi: 0,
      status: 'ACTIVE',
      joinedDate: new Date().toISOString().split('T')[0],
      avatar: initials
    });

    this.toast.success('Thành công', `Đã thêm nhân viên ${this.newForm.fullName}!`);
    this.showAddModal.set(false);
  }

  deleteStaff(id: string) {
    if (confirm('Bạn có chắc chắn muốn xóa nhân viên này?')) {
      this.gymData.deleteStaff(id);
      this.toast.info('Đã xóa', 'Nhân viên đã được xóa khỏi danh sách.');
    }
  }
}
