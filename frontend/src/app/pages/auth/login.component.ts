import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule, Router } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { UserRole } from '../../core/models/gym.model';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <!-- Brand Header -->
        <div class="auth-header">
          <div class="brand-badge">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5">
              <path d="M6 5v14M18 5v14M2 9v6M22 9v6M6 12h12" />
            </svg>
          </div>
          <h1>APEX GYM</h1>
          <p>HỆ THỐNG QUẢN LÝ THỂ HÌNH & VẬN HÀNH CLB ATHLETICS OS</p>
        </div>

        <!-- 1-Click Fast Demo Logins -->
        <div class="demo-box">
          <div class="demo-title">⚡ ĐĂNG NHẬP NHANH (MẪU KHẢO SÁT)</div>
          <div class="demo-buttons">
            <button type="button" class="btn-demo admin" (click)="quickLogin('ADMIN')">
              <span class="badge-role">ADMIN</span>
              <div class="demo-desc">
                <strong>Quản trị viên</strong>
                <small>Full quyền hệ thống</small>
              </div>
            </button>

            <button type="button" class="btn-demo staff" (click)="quickLogin('STAFF')">
              <span class="badge-role">STAFF</span>
              <div class="demo-desc">
                <strong>Nhân viên Lễ tân</strong>
                <small>Hội viên, Lịch tập, QR</small>
              </div>
            </button>

            <button type="button" class="btn-demo member" (click)="quickLogin('MEMBER')">
              <span class="badge-role">MEMBER</span>
              <div class="demo-desc">
                <strong>Hội viên Apex</strong>
                <small>Đặt lịch, VietQR, AI</small>
              </div>
            </button>
          </div>
        </div>

        <div class="divider">
          <span>HOẶC ĐĂNG NHẬP BẰNG TÀI KHOẢN</span>
        </div>

        <!-- Login Form -->
        <form (ngSubmit)="onSubmit()" class="login-form">
          <div class="form-group">
            <label class="form-label">Email đăng nhập</label>
            <input 
              type="email" 
              class="form-control" 
              [(ngModel)]="email" 
              name="email" 
              placeholder="ví dụ: admin@apex.gym" 
              required
            />
          </div>

          <div class="form-group">
            <div class="label-row">
              <label class="form-label">Mật khẩu</label>
              <a href="javascript:void(0)" class="forgot-link" (click)="toast.info('Gợi ý', 'Mật khẩu mẫu: 123456 hoặc dùng nút đăng nhập nhanh bên trên!')">Quên mật khẩu?</a>
            </div>
            <input 
              type="password" 
              class="form-control" 
              [(ngModel)]="password" 
              name="password" 
              placeholder="••••••••" 
              required
            />
          </div>

          <button type="submit" class="btn btn-primary btn-submit">
            Đăng nhập vào Hệ thống →
          </button>
        </form>

        <div class="auth-footer">
          Chưa có tài khoản hội viên? 
          <a routerLink="/register" class="link-register">Đăng ký tham gia ngay</a>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .auth-page {
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 24px;
      background: radial-gradient(circle at 50% 20%, #131f38 0%, #060e20 80%);
    }

    .auth-card {
      width: 100%;
      max-width: 480px;
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 20px;
      padding: 36px 32px;
      box-shadow: 0 25px 60px rgba(0, 0, 0, 0.7);
    }

    .auth-header {
      text-align: center;
      margin-bottom: 24px;
    }
    .brand-badge {
      width: 48px;
      height: 48px;
      margin: 0 auto 12px;
      background: linear-gradient(135deg, #16a34a 0%, #22c55e 100%);
      border-radius: 12px;
      display: flex;
      align-items: center;
      justify-content: center;
      color: #060e20;
      box-shadow: 0 4px 15px rgba(34, 197, 94, 0.4);
    }
    .brand-badge svg {
      width: 28px;
      height: 28px;
    }
    .auth-header h1 {
      font-size: 1.6rem;
      letter-spacing: 0.05em;
      margin-bottom: 4px;
    }
    .auth-header p {
      font-size: 0.7rem;
      color: #22c55e;
      letter-spacing: 0.1em;
      font-weight: 700;
    }

    .demo-box {
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 12px;
      padding: 14px;
      margin-bottom: 20px;
    }
    .demo-title {
      font-size: 0.68rem;
      font-weight: 800;
      color: #f59e0b;
      letter-spacing: 0.08em;
      margin-bottom: 10px;
    }
    .demo-buttons {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .btn-demo {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 8px 12px;
      border-radius: 8px;
      border: 1px solid rgba(255, 255, 255, 0.08);
      background: #0f182c;
      color: #f1f5f9;
      cursor: pointer;
      text-align: left;
      transition: all 0.2s;
    }
    .btn-demo:hover {
      transform: translateX(3px);
      border-color: rgba(255, 255, 255, 0.2);
    }
    .btn-demo.admin:hover { border-color: #ef4444; background: rgba(239, 68, 68, 0.1); }
    .btn-demo.staff:hover { border-color: #3b82f6; background: rgba(59, 130, 246, 0.1); }
    .btn-demo.member:hover { border-color: #22c55e; background: rgba(34, 197, 94, 0.1); }

    .badge-role {
      font-size: 0.65rem;
      font-weight: 800;
      padding: 4px 8px;
      border-radius: 4px;
      letter-spacing: 0.05em;
    }
    .btn-demo.admin .badge-role { background: #ef4444; color: #fff; }
    .btn-demo.staff .badge-role { background: #3b82f6; color: #fff; }
    .btn-demo.member .badge-role { background: #22c55e; color: #000; }

    .demo-desc strong {
      display: block;
      font-size: 0.82rem;
    }
    .demo-desc small {
      font-size: 0.7rem;
      color: #94a3b8;
    }

    .divider {
      text-align: center;
      position: relative;
      margin: 20px 0;
    }
    .divider::before {
      content: '';
      position: absolute;
      left: 0;
      top: 50%;
      width: 100%;
      height: 1px;
      background: rgba(255, 255, 255, 0.08);
    }
    .divider span {
      position: relative;
      background: #0b1326;
      padding: 0 12px;
      font-size: 0.68rem;
      color: #64748b;
      font-weight: 700;
      letter-spacing: 0.06em;
    }

    .login-form {
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    .label-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .forgot-link {
      font-size: 0.75rem;
      color: #22c55e;
      text-decoration: none;
    }
    .forgot-link:hover {
      text-decoration: underline;
    }
    .btn-submit {
      width: 100%;
      padding: 12px;
      margin-top: 6px;
      font-size: 0.95rem;
    }

    .auth-footer {
      margin-top: 24px;
      text-align: center;
      font-size: 0.82rem;
      color: #94a3b8;
    }
    .link-register {
      color: #22c55e;
      font-weight: 700;
      text-decoration: none;
    }
    .link-register:hover {
      text-decoration: underline;
    }
  `]
})
export class LoginComponent {
  auth = inject(AuthService);
  toast = inject(ToastService);
  router = inject(Router);

  email = 'admin@apex.gym';
  password = '••••••••';

  quickLogin(role: UserRole) {
    this.auth.quickLoginAs(role);
    this.toast.success('Đăng nhập thành công', `Chào mừng quay trở lại với vai trò ${role}`);
    this.auth.redirectByRole(role);
  }

  onSubmit() {
    if (!this.email) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng nhập email đăng nhập!');
      return;
    }
    const res = this.auth.login(this.email, this.password);
    if (res.success) {
      this.toast.success('Thành công', res.message);
    } else {
      this.toast.error('Lỗi', res.message);
    }
  }
}
