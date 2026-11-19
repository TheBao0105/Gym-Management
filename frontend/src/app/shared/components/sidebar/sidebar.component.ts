import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';

interface NavItem {
  label: string;
  route: string;
  icon: string;
  badge?: string;
  adminOnly?: boolean;
  staffOrAdmin?: boolean;
  memberOnly?: boolean;
}

@Component({
  selector: 'app-sidebar',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    <aside class="apex-sidebar">
      <!-- Brand Logo -->
      <div class="sidebar-brand">
        <div class="brand-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5">
            <path d="M6 5v14M18 5v14M2 9v6M22 9v6M6 12h12" />
          </svg>
        </div>
        <div class="brand-info">
          <span class="brand-name">APEX GYM</span>
          <span class="brand-sub">ATHLETICS OS</span>
        </div>
      </div>

      <!-- Navigation Links -->
      <nav class="sidebar-nav">
        <!-- ADMIN / STAFF NAVIGATION -->
        <ng-container *ngIf="auth.isAdmin() || auth.isStaff()">
          <div class="nav-section-title">VẬN HÀNH & GIÁM SÁT</div>
          
          <a routerLink="/admin/dashboard" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">📊</span>
            <span>Tổng quan Vận hành</span>
          </a>

          <a routerLink="/admin/qr-checkin" routerLinkActive="active" class="nav-item highlight-checkin">
            <span class="nav-icon">📷</span>
            <span>Trạm Quét Mã QR Check-in</span>
            <span class="nav-badge live">LIVE</span>
          </a>

          <div class="nav-section-title">NGHIỆP VỤ PHÒNG TẬP</div>

          <a routerLink="/admin/members" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">👥</span>
            <span>Quản lý Hội viên</span>
          </a>

          <a routerLink="/admin/bookings" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">📝</span>
            <span>Quản lý Đặt lịch</span>
          </a>

          <a routerLink="/admin/schedule" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">📅</span>
            <span>Quản lý Lịch tập</span>
          </a>

          <a routerLink="/admin/trainers" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">🏋️</span>
            <span>Quản lý Huấn luyện viên</span>
          </a>

          <a routerLink="/admin/rooms" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">🏢</span>
            <span>Quản lý Phòng tập</span>
          </a>

          <a routerLink="/admin/packages" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">🏷️</span>
            <span>Quản lý Gói tập</span>
          </a>

          <a routerLink="/admin/payments" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">💳</span>
            <span>Quản lý Thanh toán</span>
          </a>

          <!-- ADMIN ONLY SECTION -->
          <ng-container *ngIf="auth.isAdmin()">
            <div class="nav-section-title">QUẢN TRỊ CAO CẤP (ADMIN)</div>

            <a routerLink="/admin/accounts" routerLinkActive="active" class="nav-item">
              <span class="nav-icon">🔐</span>
              <span>Quản lý Tài khoản</span>
            </a>

            <a routerLink="/admin/staff" routerLinkActive="active" class="nav-item">
              <span class="nav-icon">👔</span>
              <span>Quản lý Nhân viên</span>
            </a>

            <a routerLink="/admin/reports" routerLinkActive="active" class="nav-item">
              <span class="nav-icon">📈</span>
              <span>Thống kê & Báo cáo</span>
            </a>
          </ng-container>
        </ng-container>

        <!-- MEMBER NAVIGATION -->
        <ng-container *ngIf="auth.isMember()">
          <div class="nav-section-title">HỘI VIÊN PORTAL</div>

          <a routerLink="/portal/dashboard" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">⚡</span>
            <span>Tổng quan Cá nhân</span>
          </a>

          <a routerLink="/portal/my-qr" routerLinkActive="active" class="nav-item highlight-checkin">
            <span class="nav-icon">🪪</span>
            <span>Thẻ & Mã QR Check-in</span>
          </a>

          <div class="nav-section-title">LỊCH TRÌNH & ĐẶT CHỖ</div>

          <a routerLink="/portal/booking" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">🗓️</span>
            <span>Đặt Lịch Tập (Lớp & PT)</span>
          </a>

          <a routerLink="/portal/history" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">📖</span>
            <span>Xem Lịch Sử Tập</span>
          </a>

          <div class="nav-section-title">THANH TOÁN & GÓI TẬP</div>

          <a routerLink="/portal/payment" routerLinkActive="active" class="nav-item">
            <span class="nav-icon">💸</span>
            <span>Thanh Toán Trực Tuyến</span>
            <span class="nav-badge vietqr">VietQR</span>
          </a>
        </ng-container>

        <!-- GENERAL / ASSISTANT SECTION -->
        <div class="nav-section-title">TRỢ LÝ THÔNG MINH</div>
        <a routerLink="/ai-coach" routerLinkActive="active" class="nav-item ai-item">
          <span class="nav-icon">🤖</span>
          <span>Chatbot AI Tư Vấn</span>
          <span class="nav-badge ai">AI Coach</span>
        </a>
      </nav>

      <!-- Sidebar Footer -->
      <div class="sidebar-footer">
        <div class="club-chip">
          <span class="chip-dot"></span>
          <span>Hệ thống Apex OS 2026.1</span>
        </div>
      </div>
    </aside>
  `,
  styles: [`
    .apex-sidebar {
      width: 260px;
      background-color: #0b1326;
      border-right: 1px solid rgba(255, 255, 255, 0.08);
      display: flex;
      flex-direction: column;
      padding: 24px 16px;
      flex-shrink: 0;
      height: 100vh;
      position: sticky;
      top: 0;
      overflow-y: auto;
    }

    .sidebar-brand {
      display: flex;
      align-items: center;
      gap: 12px;
      margin-bottom: 24px;
      padding-left: 8px;
    }
    .brand-icon {
      width: 38px;
      height: 38px;
      border-radius: 10px;
      background: linear-gradient(135deg, #16a34a 0%, #22c55e 100%);
      color: #060e20;
      display: flex;
      align-items: center;
      justify-content: center;
      box-shadow: 0 4px 12px rgba(34, 197, 94, 0.3);
    }
    .brand-icon svg {
      width: 22px;
      height: 22px;
    }
    .brand-name {
      font-weight: 800;
      font-size: 1.15rem;
      letter-spacing: 0.04em;
      display: block;
      color: #f1f5f9;
    }
    .brand-sub {
      font-size: 0.65rem;
      color: #22c55e;
      letter-spacing: 0.12em;
      font-weight: 700;
      display: block;
    }

    .sidebar-nav {
      display: flex;
      flex-direction: column;
      gap: 4px;
      flex: 1;
    }

    .nav-section-title {
      font-size: 0.65rem;
      font-weight: 800;
      color: #64748b;
      letter-spacing: 0.08em;
      padding: 12px 12px 6px 12px;
      text-transform: uppercase;
    }

    .nav-item {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 10px 14px;
      border-radius: 10px;
      color: #94a3b8;
      text-decoration: none;
      font-size: 0.88rem;
      font-weight: 500;
      transition: all 0.2s cubic-bezier(0.16, 1, 0.3, 1);
      position: relative;
    }
    .nav-item:hover {
      color: #f1f5f9;
      background: rgba(255, 255, 255, 0.04);
      transform: translateX(2px);
    }
    .nav-item.active {
      color: #22c55e;
      background: rgba(34, 197, 94, 0.12);
      font-weight: 700;
      border-left: 3px solid #22c55e;
    }
    .nav-icon {
      font-size: 1rem;
      width: 20px;
      display: flex;
      align-items: center;
      justify-content: center;
    }

    .highlight-checkin {
      border: 1px dashed rgba(34, 197, 94, 0.3);
      background: rgba(34, 197, 94, 0.05);
    }
    .highlight-checkin:hover {
      border-color: #22c55e;
      background: rgba(34, 197, 94, 0.1);
    }

    .ai-item {
      background: linear-gradient(90deg, rgba(168, 85, 247, 0.08) 0%, transparent 100%);
      border: 1px solid rgba(168, 85, 247, 0.2);
    }
    .ai-item.active {
      color: #a855f7;
      border-color: #a855f7;
      border-left: 3px solid #a855f7;
      background: rgba(168, 85, 247, 0.15);
    }

    .nav-badge {
      margin-left: auto;
      font-size: 0.65rem;
      font-weight: 800;
      padding: 2px 6px;
      border-radius: 4px;
      letter-spacing: 0.04em;
    }
    .nav-badge.live {
      background: #22c55e;
      color: #060e20;
    }
    .nav-badge.vietqr {
      background: #3b82f6;
      color: #fff;
    }
    .nav-badge.ai {
      background: #a855f7;
      color: #fff;
    }

    .sidebar-footer {
      padding-top: 16px;
      border-top: 1px solid rgba(255, 255, 255, 0.08);
    }
    .club-chip {
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: 0.72rem;
      color: #64748b;
      padding: 6px 10px;
      background: #131b2e;
      border-radius: 6px;
    }
    .chip-dot {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: #22c55e;
    }
  `]
})
export class SidebarComponent {
  auth = inject(AuthService);
}
