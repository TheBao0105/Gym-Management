import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { UserRole } from '../../../core/models/gym.model';

@Component({
  selector: 'app-header',
  standalone: true,
  imports: [CommonModule],
  template: `
    <header class="apex-header">
      <!-- Search Bar -->
      <div class="search-bar">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
          <circle cx="11" cy="11" r="8"></circle>
          <line x1="21" y1="21" x2="16.65" y2="16.65"></line>
        </svg>
        <input type="text" placeholder="Tìm hội viên, hợp đồng, lịch tập, hóa đơn... (Ctrl+K)" />
      </div>

      <!-- Actions & Profile -->
      <div class="header-actions">
        <!-- Live Facility Badge -->
        <div class="branch-select">
          <span class="branch-tag">Apex Flagship Q.1</span>
          <span class="live-indicator"><span class="dot"></span> LIVE OS</span>
        </div>

        <!-- 1-Click Fast Role Switcher for Testing -->
        <div class="role-switcher" (click)="toggleRoleMenu()">
          <span class="switch-label">Vai trò:</span>
          <span 
            class="current-role-badge"
            [ngClass]="{
              'badge-admin': auth.isAdmin(),
              'badge-staff': auth.isStaff(),
              'badge-member': auth.isMember()
            }"
          >
            {{ getRoleDisplayName(auth.userRole()) }} ▾
          </span>

          <!-- Dropdown menu -->
          <div class="role-dropdown" *ngIf="showRoleMenu()">
            <div class="role-dropdown-header">CHUYỂN VAI TRÒ NHANH</div>
            <button 
              class="role-opt" 
              [class.active]="auth.isAdmin()"
              (click)="switchRole('ADMIN', $event)"
            >
              <span class="opt-badge admin">ADMIN</span>
              <div>
                <strong>Trần Nhật Nam</strong>
                <small>Quản lý toàn hệ thống</small>
              </div>
            </button>
            <button 
              class="role-opt" 
              [class.active]="auth.isStaff()"
              (click)="switchRole('STAFF', $event)"
            >
              <span class="opt-badge staff">STAFF</span>
              <div>
                <strong>Lê Thùy Linh</strong>
                <small>Nhân viên Lễ tân / CSKH</small>
              </div>
            </button>
            <button 
              class="role-opt" 
              [class.active]="auth.isMember()"
              (click)="switchRole('MEMBER', $event)"
            >
              <span class="opt-badge member">MEMBER</span>
              <div>
                <strong>Nguyễn Minh Tâm</strong>
                <small>Hội viên VIP Gold</small>
              </div>
            </button>
          </div>
        </div>

        <!-- Notification Bell -->
        <button class="notify-btn" (click)="toggleNotif()" aria-label="Thông báo">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"></path>
            <path d="M13.73 21a2 2 0 0 1-3.46 0"></path>
          </svg>
          <span class="badge-dot"></span>
        </button>

        <!-- Notification Popover -->
        <div class="notif-dropdown" *ngIf="showNotif()">
          <div class="notif-header">
            <strong>Thông báo vận hành</strong>
            <span class="badge-count">3 mới</span>
          </div>
          <div class="notif-list">
            <div class="notif-item">
              <span class="notif-icon">💳</span>
              <div>
                <strong>Thanh toán VietQR thành công</strong>
                <p>Hội viên #APX-8821 thanh toán 8.400.000đ</p>
                <small>5 phút trước</small>
              </div>
            </div>
            <div class="notif-item">
              <span class="notif-icon">🏋️</span>
              <div>
                <strong>Lớp HIIT sắp diễn ra</strong>
                <p>Studio 1 đã đủ 16/16 học viên (18:00)</p>
                <small>25 phút trước</small>
              </div>
            </div>
            <div class="notif-item">
              <span class="notif-icon">⚠️</span>
              <div>
                <strong>Thẻ sắp hết hạn</strong>
                <p>Hội viên Trần Hoàng Nam cần gia hạn trong 3 ngày</p>
                <small>1 giờ trước</small>
              </div>
            </div>
          </div>
        </div>

        <!-- User Profile Pill -->
        <div class="user-profile">
          <div class="user-avatar">{{ auth.currentUser()?.avatar || 'AP' }}</div>
          <div class="user-text">
            <span class="user-name">{{ auth.currentUser()?.fullName || 'Người dùng' }}</span>
            <span class="user-role-label">{{ auth.currentUser()?.role }}</span>
          </div>
          <button class="btn-logout" (click)="logout()" title="Đăng xuất">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"></path>
              <polyline points="16 17 21 12 16 7"></polyline>
              <line x1="21" y1="12" x2="9" y2="12"></line>
            </svg>
          </button>
        </div>
      </div>
    </header>
  `,
  styles: [`
    .apex-header {
      height: 70px;
      background-color: #0b1326;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);
      padding: 0 28px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      position: sticky;
      top: 0;
      z-index: 50;
      gap: 20px;
    }

    .search-bar {
      position: relative;
      width: 360px;
    }
    .search-bar svg {
      position: absolute;
      left: 12px;
      top: 50%;
      transform: translateY(-50%);
      width: 17px;
      height: 17px;
      color: #94a3b8;
    }
    .search-bar input {
      width: 100%;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 9999px;
      padding: 9px 16px 9px 38px;
      color: #f1f5f9;
      font-size: 0.85rem;
      outline: none;
      transition: all 0.2s;
    }
    .search-bar input:focus {
      border-color: #22c55e;
      box-shadow: 0 0 0 3px rgba(34, 197, 94, 0.2);
    }

    .header-actions {
      display: flex;
      align-items: center;
      gap: 16px;
      position: relative;
    }

    .branch-select {
      display: flex;
      align-items: center;
      gap: 10px;
      background: #131b2e;
      padding: 6px 14px;
      border-radius: 8px;
      border: 1px solid rgba(255, 255, 255, 0.06);
    }
    .branch-tag {
      font-weight: 700;
      font-size: 0.82rem;
      letter-spacing: 0.02em;
    }
    .live-indicator {
      display: flex;
      align-items: center;
      gap: 6px;
      color: #22c55e;
      font-size: 0.65rem;
      font-weight: 800;
      letter-spacing: 0.08em;
    }
    .dot {
      width: 6px;
      height: 6px;
      background: #22c55e;
      border-radius: 50%;
      animation: blink 1.5s infinite;
    }
    @keyframes blink {
      0%, 100% { opacity: 1; }
      50% { opacity: 0.3; }
    }

    /* Role Switcher */
    .role-switcher {
      position: relative;
      cursor: pointer;
      display: flex;
      align-items: center;
      gap: 8px;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.1);
      padding: 6px 12px;
      border-radius: 8px;
      user-select: none;
    }
    .switch-label {
      font-size: 0.75rem;
      color: #94a3b8;
    }
    .current-role-badge {
      font-size: 0.75rem;
      font-weight: 800;
      padding: 3px 8px;
      border-radius: 4px;
      letter-spacing: 0.05em;
    }
    .badge-admin {
      background: rgba(239, 68, 68, 0.2);
      color: #ef4444;
      border: 1px solid rgba(239, 68, 68, 0.4);
    }
    .badge-staff {
      background: rgba(59, 130, 246, 0.2);
      color: #3b82f6;
      border: 1px solid rgba(59, 130, 246, 0.4);
    }
    .badge-member {
      background: rgba(34, 197, 94, 0.2);
      color: #22c55e;
      border: 1px solid rgba(34, 197, 94, 0.4);
    }

    .role-dropdown {
      position: absolute;
      top: 48px;
      right: 0;
      width: 260px;
      background: #0f182c;
      border: 1px solid rgba(255, 255, 255, 0.12);
      border-radius: 12px;
      box-shadow: 0 15px 35px rgba(0, 0, 0, 0.6);
      padding: 8px;
      z-index: 100;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .role-dropdown-header {
      padding: 6px 10px;
      font-size: 0.68rem;
      font-weight: 800;
      color: #64748b;
      letter-spacing: 0.08em;
    }
    .role-opt {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 8px 10px;
      background: transparent;
      border: none;
      border-radius: 8px;
      color: #f1f5f9;
      cursor: pointer;
      text-align: left;
      transition: background 0.2s;
    }
    .role-opt:hover, .role-opt.active {
      background: #1c263d;
    }
    .opt-badge {
      font-size: 0.65rem;
      font-weight: 800;
      padding: 2px 6px;
      border-radius: 4px;
    }
    .opt-badge.admin { background: #ef4444; color: #fff; }
    .opt-badge.staff { background: #3b82f6; color: #fff; }
    .opt-badge.member { background: #22c55e; color: #000; }
    .role-opt strong {
      display: block;
      font-size: 0.85rem;
    }
    .role-opt small {
      display: block;
      font-size: 0.7rem;
      color: #94a3b8;
    }

    /* Notifications */
    .notify-btn {
      width: 38px;
      height: 38px;
      border-radius: 8px;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      color: #94a3b8;
      display: flex;
      align-items: center;
      justify-content: center;
      cursor: pointer;
      position: relative;
    }
    .notify-btn:hover {
      color: #fff;
      border-color: rgba(255, 255, 255, 0.2);
    }
    .notify-btn svg {
      width: 18px;
      height: 18px;
    }
    .badge-dot {
      position: absolute;
      top: 9px;
      right: 9px;
      width: 7px;
      height: 7px;
      background: #ef4444;
      border-radius: 50%;
    }

    .notif-dropdown {
      position: absolute;
      top: 50px;
      right: 180px;
      width: 320px;
      background: #0f182c;
      border: 1px solid rgba(255, 255, 255, 0.12);
      border-radius: 12px;
      box-shadow: 0 15px 35px rgba(0, 0, 0, 0.6);
      z-index: 100;
      overflow: hidden;
    }
    .notif-header {
      padding: 12px 16px;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);
      display: flex;
      align-items: center;
      justify-content: space-between;
      font-size: 0.85rem;
    }
    .badge-count {
      background: rgba(34, 197, 94, 0.2);
      color: #22c55e;
      font-size: 0.7rem;
      padding: 2px 6px;
      border-radius: 9999px;
      font-weight: 700;
    }
    .notif-list {
      display: flex;
      flex-direction: column;
    }
    .notif-item {
      display: flex;
      gap: 12px;
      padding: 12px 16px;
      border-bottom: 1px solid rgba(255, 255, 255, 0.05);
      transition: background 0.2s;
    }
    .notif-item:hover {
      background: #1c263d;
    }
    .notif-icon {
      font-size: 1.2rem;
    }
    .notif-item strong {
      display: block;
      font-size: 0.82rem;
    }
    .notif-item p {
      font-size: 0.75rem;
      color: #94a3b8;
      margin: 2px 0;
    }
    .notif-item small {
      font-size: 0.68rem;
      color: #64748b;
    }

    /* User Profile */
    .user-profile {
      display: flex;
      align-items: center;
      gap: 10px;
      padding-left: 12px;
      border-left: 1px solid rgba(255, 255, 255, 0.08);
    }
    .user-avatar {
      width: 36px;
      height: 36px;
      border-radius: 8px;
      background: #22c55e;
      color: #060e20;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.85rem;
    }
    .user-text {
      display: flex;
      flex-direction: column;
    }
    .user-name {
      font-size: 0.85rem;
      font-weight: 700;
      line-height: 1.2;
    }
    .user-role-label {
      font-size: 0.65rem;
      color: #22c55e;
      font-weight: 700;
      letter-spacing: 0.05em;
    }
    .btn-logout {
      background: transparent;
      border: none;
      color: #94a3b8;
      cursor: pointer;
      padding: 6px;
      border-radius: 6px;
      display: flex;
      align-items: center;
      justify-content: center;
      margin-left: 4px;
      transition: all 0.2s;
    }
    .btn-logout:hover {
      color: #ef4444;
      background: rgba(239, 68, 68, 0.1);
    }
    .btn-logout svg {
      width: 17px;
      height: 17px;
    }
  `]
})
export class HeaderComponent {
  auth = inject(AuthService);
  router = inject(Router);

  showRoleMenu = signal(false);
  showNotif = signal(false);

  toggleRoleMenu() {
    this.showRoleMenu.update(v => !v);
    this.showNotif.set(false);
  }

  toggleNotif() {
    this.showNotif.update(v => !v);
    this.showRoleMenu.set(false);
  }

  getRoleDisplayName(role: UserRole | null): string {
    switch (role) {
      case 'ADMIN': return 'Quản Trị Viên (Admin)';
      case 'STAFF': return 'Nhân Viên (Staff)';
      case 'MEMBER': return 'Hội Viên (Member)';
      default: return 'Khách';
    }
  }

  switchRole(role: UserRole, event: Event) {
    event.stopPropagation();
    this.auth.quickLoginAs(role);
    this.showRoleMenu.set(false);
    this.auth.redirectByRole(role);
  }

  logout() {
    this.auth.logout();
  }
}
