import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule, Router } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { ToastService } from '../../core/services/toast.service';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <div class="auth-header">
          <div class="brand-badge">⚡</div>
          <h1>ĐĂNG KÝ HỘI VIÊN MỚI</h1>
          <p>GIA NHẬP CỘNG ĐỒNG THỂ HÌNH ĐỈNG CAO APEX ATHLETICS</p>
        </div>

        <form (ngSubmit)="onSubmit()" class="register-form">
          <div class="form-group">
            <label class="form-label">Họ và tên *</label>
            <input 
              type="text" 
              class="form-control" 
              [(ngModel)]="fullName" 
              name="fullName" 
              placeholder="ví dụ: Nguyễn Minh Đức" 
              required
            />
          </div>

          <div class="form-row">
            <div class="form-group">
              <label class="form-label">Email *</label>
              <input 
                type="email" 
                class="form-control" 
                [(ngModel)]="email" 
                name="email" 
                placeholder="duc.nguyen@gmail.com" 
                required
              />
            </div>

            <div class="form-group">
              <label class="form-label">Số điện thoại *</label>
              <input 
                type="tel" 
                class="form-control" 
                [(ngModel)]="phone" 
                name="phone" 
                placeholder="0912345678" 
                required
              />
            </div>
          </div>

          <div class="form-group">
            <label class="form-label">Mật khẩu *</label>
            <input 
              type="password" 
              class="form-control" 
              [(ngModel)]="password" 
              name="password" 
              placeholder="Tối thiểu 6 ký tự" 
              required
            />
          </div>

          <div class="features-note">
            ✓ Cấp thẻ Hội viên điện tử & Mã QR Check-in ngay sau khi đăng ký.<br/>
            ✓ Tặng 01 buổi tập cùng Huấn luyện viên cá nhân (PT).<br/>
            ✓ Đo chỉ số cơ thể InBody miễn phí tại phòng tập.
          </div>

          <button type="submit" class="btn btn-primary btn-submit">
            Tạo Tài Khoản & Kích Hoạt Thẻ →
          </button>
        </form>

        <div class="auth-footer">
          Đã có thẻ hội viên hoặc tài khoản? 
          <a routerLink="/login" class="link-login">Đăng nhập tại đây</a>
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
      max-width: 520px;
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
      width: 44px;
      height: 44px;
      margin: 0 auto 10px;
      background: #22c55e;
      border-radius: 12px;
      display: flex;
      align-items: center;
      justify-content: center;
      color: #060e20;
      font-size: 1.4rem;
      font-weight: 800;
    }
    .auth-header h1 {
      font-size: 1.4rem;
      letter-spacing: 0.04em;
      margin-bottom: 4px;
    }
    .auth-header p {
      font-size: 0.68rem;
      color: #22c55e;
      letter-spacing: 0.08em;
      font-weight: 700;
    }

    .register-form {
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 16px;
    }

    .features-note {
      background: rgba(34, 197, 94, 0.08);
      border: 1px solid rgba(34, 197, 94, 0.2);
      border-radius: 10px;
      padding: 12px 14px;
      font-size: 0.78rem;
      color: #a7f3d0;
      line-height: 1.6;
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
    .link-login {
      color: #22c55e;
      font-weight: 700;
      text-decoration: none;
    }
  `]
})
export class RegisterComponent {
  auth = inject(AuthService);
  toast = inject(ToastService);
  router = inject(Router);

  fullName = '';
  email = '';
  phone = '';
  password = '';

  onSubmit() {
    if (!this.fullName || !this.email || !this.phone || !this.password) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng điền đầy đủ các trường bắt buộc!');
      return;
    }

    const res = this.auth.register({
      fullName: this.fullName,
      email: this.email,
      phone: this.phone,
      password: this.password
    });

    if (res.success) {
      this.toast.success('Thành công', res.message);
    } else {
      this.toast.error('Lỗi', res.message);
    }
  }
}
