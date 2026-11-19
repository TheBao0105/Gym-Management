import { Component, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { User, UserRole } from '../../../core/models/gym.model';

@Component({
  selector: 'app-account-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="accounts-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Tài Khoản Hệ Thống (Admin Only)</h2>
          <p class="subtitle">Phân quyền vai trò Quản trị viên, Nhân viên và Hội viên đăng nhập hệ thống OS</p>
        </div>
        <button class="btn btn-primary" (click)="showAddModal.set(true)">
          + Tạo Tài Khoản Mới
        </button>
      </div>

      <!-- FILTERS -->
      <div class="filters-bar">
        <div class="search-box">
          <input 
            type="text" 
            [(ngModel)]="searchQuery" 
            placeholder="Tìm tài khoản theo tên, email, username..." 
          />
        </div>

        <div class="role-tabs">
          <button [class.active]="roleFilter() === 'ALL'" (click)="roleFilter.set('ALL')">Tất cả</button>
          <button [class.active]="roleFilter() === 'ADMIN'" (click)="roleFilter.set('ADMIN')">Admin</button>
          <button [class.active]="roleFilter() === 'STAFF'" (click)="roleFilter.set('STAFF')">Nhân viên</button>
          <button [class.active]="roleFilter() === 'MEMBER'" (click)="roleFilter.set('MEMBER')">Hội viên</button>
        </div>
      </div>

      <!-- ACCOUNTS TABLE -->
      <div class="data-table-container">
        <table class="data-table">
          <thead>
            <tr>
              <th>NGƯỜI DÙNG</th>
              <th>TÊN ĐĂNG NHẬP</th>
              <th>VAI TRÒ</th>
              <th>SỐ ĐIỆN THOẠI</th>
              <th>NGÀY TẠO</th>
              <th>TRẠNG THÁI</th>
              <th style="text-align: right;">THAO TÁC</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngFor="let u of filteredUsers()">
              <td>
                <div class="user-meta">
                  <div class="u-avatar">{{ u.avatar }}</div>
                  <div>
                    <strong>{{ u.fullName }}</strong>
                    <small>{{ u.email }}</small>
                  </div>
                </div>
              </td>
              <td><span class="font-mono text-cyan">{{ u.username }}</span></td>
              <td>
                <span 
                  class="badge"
                  [ngClass]="{
                    'badge-danger': u.role === 'ADMIN',
                    'badge-info': u.role === 'STAFF',
                    'badge-success': u.role === 'MEMBER'
                  }"
                >
                  {{ u.role }}
                </span>
              </td>
              <td class="font-mono">{{ u.phone }}</td>
              <td class="font-mono text-dim">{{ u.createdAt }}</td>
              <td>
                <span 
                  class="badge"
                  [ngClass]="u.status === 'ACTIVE' ? 'badge-success' : 'badge-danger'"
                >
                  {{ u.status === 'ACTIVE' ? 'Hoạt động' : 'Đã khóa' }}
                </span>
              </td>
              <td style="text-align: right;">
                <div class="actions">
                  <button 
                    class="btn btn-sm"
                    [ngClass]="u.status === 'ACTIVE' ? 'btn-danger' : 'btn-secondary'"
                    (click)="toggleStatus(u)"
                    title="Khóa hoặc Mở khóa"
                  >
                    {{ u.status === 'ACTIVE' ? 'Khóa' : 'Mở' }}
                  </button>
                  <button class="btn-icon text-red" (click)="deleteUser(u)" title="Xóa tài khoản">🗑️</button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- MODAL: ADD ACCOUNT -->
      <div class="modal-backdrop" *ngIf="showAddModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Tạo Tài Khoản Hệ Thống Mới</h3>
            <button class="btn-icon" (click)="showAddModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="saveUser()">
              <div class="form-group">
                <label class="form-label">Họ và tên *</label>
                <input type="text" class="form-control" [(ngModel)]="newForm.fullName" name="fullName" required placeholder="Trần Văn B" />
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Tên đăng nhập (Username) *</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.username" name="username" required placeholder="tranvanb" />
                </div>
                <div class="form-group">
                  <label class="form-label">Email *</label>
                  <input type="email" class="form-control" [(ngModel)]="newForm.email" name="email" required placeholder="vanb@apex.gym" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Vai trò (Role) *</label>
                  <select class="form-control" [(ngModel)]="newForm.role" name="role">
                    <option value="ADMIN">Quản Trị Viên (ADMIN)</option>
                    <option value="STAFF">Nhân Viên (STAFF)</option>
                    <option value="MEMBER">Hội Viên (MEMBER)</option>
                  </select>
                </div>
                <div class="form-group">
                  <label class="form-label">Số điện thoại</label>
                  <input type="tel" class="form-control" [(ngModel)]="newForm.phone" name="phone" placeholder="0988112233" />
                </div>
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showAddModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Tạo Tài Khoản</button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .accounts-page {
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

    .role-tabs {
      display: flex;
      gap: 6px;
      background: #131b2e;
      padding: 4px;
      border-radius: 8px;
    }
    .role-tabs button {
      background: transparent;
      border: none;
      color: #94a3b8;
      padding: 6px 12px;
      border-radius: 6px;
      font-size: 0.78rem;
      font-weight: 700;
      cursor: pointer;
    }
    .role-tabs button.active {
      background: #22c55e;
      color: #060e20;
    }

    .user-meta {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .u-avatar {
      width: 32px;
      height: 32px;
      border-radius: 8px;
      background: #1c263d;
      color: #22c55e;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.75rem;
    }
    .user-meta strong {
      display: block;
      font-size: 0.85rem;
    }
    .user-meta small {
      font-size: 0.7rem;
      color: #64748b;
    }

    .actions {
      display: flex;
      justify-content: flex-end;
      gap: 6px;
    }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }
  `]
})
export class AccountManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  searchQuery = '';
  roleFilter = signal<string>('ALL');
  showAddModal = signal(false);

  newForm = {
    fullName: '',
    username: '',
    email: '',
    phone: '',
    role: 'STAFF' as UserRole
  };

  filteredUsers = computed(() => {
    let list = this.gymData.users();

    if (this.roleFilter() !== 'ALL') {
      list = list.filter(u => u.role === this.roleFilter());
    }

    if (this.searchQuery.trim()) {
      const q = this.searchQuery.toLowerCase();
      list = list.filter(u =>
        u.fullName.toLowerCase().includes(q) ||
        u.email.toLowerCase().includes(q) ||
        u.username.toLowerCase().includes(q) ||
        u.phone.includes(q)
      );
    }

    return list;
  });

  saveUser() {
    if (!this.newForm.fullName || !this.newForm.username || !this.newForm.email) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng điền họ tên, tên đăng nhập và email!');
      return;
    }

    const initials = this.newForm.fullName.split(' ').map(n => n[0]).join('').slice(0, 2).toUpperCase();

    this.gymData.addUser({
      fullName: this.newForm.fullName,
      username: this.newForm.username,
      email: this.newForm.email,
      phone: this.newForm.phone || '0900000000',
      role: this.newForm.role,
      avatar: initials,
      status: 'ACTIVE'
    });

    this.toast.success('Thành công', `Đã tạo tài khoản cho ${this.newForm.fullName} (${this.newForm.role})!`);
    this.showAddModal.set(false);
  }

  toggleStatus(u: User) {
    this.gymData.toggleUserStatus(u.id);
    this.toast.info('Cập nhật trạng thái', `Đã ${u.status === 'ACTIVE' ? 'khóa' : 'mở khóa'} tài khoản ${u.username}!`);
  }

  deleteUser(u: User) {
    if (confirm(`Bạn có chắc chắn muốn xóa tài khoản "${u.username}"?`)) {
      this.gymData.deleteUser(u.id);
      this.toast.info('Đã xóa', 'Tài khoản đã được xóa khỏi hệ thống.');
    }
  }
}
