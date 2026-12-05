import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';
import { GenderType, MemberDto } from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-member-profile',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">Hồ sơ cá nhân & Bảo mật</h1>
          <p class="gp-page-subtitle">Cập nhật thông tin liên hệ, chỉ số cơ thể và đổi mật khẩu tài khoản</p>
        </div>
      </div>

      <div class="gp-tabs" style="margin-bottom: 20px;">
        <button
          type="button"
          class="gp-tab"
          [class.active]="activeTab() === 'profile'"
          (click)="activeTab.set('profile')"
        >
          Thông tin cá nhân
        </button>
        <button
          type="button"
          class="gp-tab"
          [class.active]="activeTab() === 'password'"
          (click)="activeTab.set('password')"
        >
          Đổi mật khẩu
        </button>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading() && activeTab() === 'profile'">
        <div class="gp-spinner"></div>
        <h3>Đang tải hồ sơ hội viên...</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error() && activeTab() === 'profile'">
        <h3>Không thể tải hồ sơ</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadProfile()">Thử lại</button>
      </div>

      <!-- Profile Tab -->
      <div class="gp-profile-grid" *ngIf="!loading() && !error() && activeTab() === 'profile' && profile()">
        <div class="gp-card gp-profile-summary">
          <div class="gp-profile-avatar">{{ initials() }}</div>
          <h3 class="gp-profile-name">{{ profile()!.fullName }}</h3>
          <span class="gp-code-pill mono">{{ profile()!.memberCode }}</span>

          <div class="gp-profile-stats">
            <div class="gp-stat-row">
              <span>Trạng thái hội viên</span>
              <span class="gp-badge" [ngClass]="profile()!.status === 'ACTIVE' ? 'gp-badge-success' : 'gp-badge-neutral'">
                {{ profile()!.status }}
              </span>
            </div>
            <div class="gp-stat-row">
              <span>Ngày tham gia</span>
              <strong class="tabular-nums">{{ profile()!.joinDate }}</strong>
            </div>
            <div class="gp-stat-row">
              <span>Tổng lượt đăng ký gói</span>
              <strong class="tabular-nums">{{ profile()!.totalMemberships }}</strong>
            </div>
          </div>
        </div>

        <form class="gp-card gp-card-pad" (ngSubmit)="saveProfile()">
          <h3 class="gp-section-title">Chi tiết hồ sơ</h3>

          <div class="gp-form-grid">
            <div class="gp-field">
              <label class="gp-label">Họ và tên *</label>
              <input type="text" class="gp-input" [(ngModel)]="form.fullName" name="fullName" required />
            </div>

            <div class="gp-field">
              <label class="gp-label">Email đăng nhập</label>
              <input type="email" class="gp-input" [value]="profile()!.email" disabled />
            </div>

            <div class="gp-field">
              <label class="gp-label">Số điện thoại</label>
              <input type="tel" class="gp-input" [(ngModel)]="form.phone" name="phone" />
            </div>

            <div class="gp-field">
              <label class="gp-label">Giới tính</label>
              <select class="gp-select" [(ngModel)]="form.gender" name="gender">
                <option value="">-- Chọn giới tính --</option>
                <option value="MALE">Nam</option>
                <option value="FEMALE">Nữ</option>
                <option value="OTHER">Khác</option>
              </select>
            </div>

            <div class="gp-field">
              <label class="gp-label">Ngày sinh</label>
              <input type="date" class="gp-input" [(ngModel)]="form.dateOfBirth" name="dateOfBirth" />
            </div>

            <div class="gp-field">
              <label class="gp-label">Địa chỉ</label>
              <input type="text" class="gp-input" [(ngModel)]="form.address" name="address" placeholder="Quận/Huyện, Thành phố" />
            </div>

            <div class="gp-field">
              <label class="gp-label">Chiều cao (cm)</label>
              <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.heightCm" name="heightCm" min="100" max="250" />
            </div>

            <div class="gp-field">
              <label class="gp-label">Cân nặng (kg)</label>
              <input type="number" step="0.1" class="gp-input tabular-nums" [(ngModel)]="form.weightKg" name="weightKg" min="25" max="300" />
            </div>

            <div class="gp-field">
              <label class="gp-label">Người liên hệ khẩn cấp</label>
              <input type="text" class="gp-input" [(ngModel)]="form.emergencyContactName" name="emergencyContactName" />
            </div>

            <div class="gp-field">
              <label class="gp-label">SĐT người liên hệ khẩn cấp</label>
              <input type="tel" class="gp-input" [(ngModel)]="form.emergencyContactPhone" name="emergencyContactPhone" />
            </div>
          </div>

          <div class="gp-form-actions">
            <button type="submit" class="btn btn-primary" [disabled]="savingProfile()">
              {{ savingProfile() ? 'Đang lưu...' : 'Lưu thay đổi' }}
            </button>
          </div>
        </form>
      </div>

      <!-- Password Tab -->
      <div class="gp-card gp-card-pad gp-password-card" *ngIf="activeTab() === 'password'">
        <h3 class="gp-section-title">Đổi mật khẩu tài khoản</h3>
        <p class="gp-section-desc">Sử dụng mật khẩu mạnh từ 6 ký tự trở lên để bảo vệ tài khoản hội viên của bạn.</p>

        <div class="gp-alert gp-alert-danger" *ngIf="passwordError()" style="margin-bottom: 14px;">
          {{ passwordError() }}
        </div>

        <form (ngSubmit)="submitChangePassword()" class="gp-password-form">
          <div class="gp-field">
            <label class="gp-label">Mật khẩu hiện tại *</label>
            <input type="password" class="gp-input" [(ngModel)]="pwdForm.currentPassword" name="currentPassword" required />
          </div>

          <div class="gp-field">
            <label class="gp-label">Mật khẩu mới *</label>
            <input type="password" class="gp-input" [(ngModel)]="pwdForm.newPassword" name="newPassword" required />
          </div>

          <div class="gp-field">
            <label class="gp-label">Xác nhận mật khẩu mới *</label>
            <input type="password" class="gp-input" [(ngModel)]="pwdForm.confirmPassword" name="confirmPassword" required />
          </div>

          <div class="gp-form-actions">
            <button type="submit" class="btn btn-primary" [disabled]="savingPassword()">
              {{ savingPassword() ? 'Đang cập nhật...' : 'Cập nhật mật khẩu' }}
            </button>
          </div>
        </form>
      </div>
    </div>
  `,
  styles: [`
    .gp-profile-grid {
      display: grid;
      grid-template-columns: 300px 1fr;
      gap: 20px;
      align-items: start;
    }
    .gp-profile-summary {
      padding: 28px 22px;
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
    }
    .gp-profile-avatar {
      width: 72px;
      height: 72px;
      border-radius: 50%;
      background: #eff6ff;
      color: #1d4ed8;
      border: 2px solid #bfdbfe;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 1.5rem;
      font-weight: 700;
      margin-bottom: 12px;
    }
    .gp-profile-name {
      font-size: 1.125rem;
      font-weight: 700;
      color: var(--gp-heading);
    }
    .gp-code-pill {
      margin-top: 6px;
      font-size: 0.75rem;
      font-weight: 600;
      padding: 3px 10px;
      border-radius: 999px;
      background: #f1f5f9;
      color: var(--gp-heading);
    }
    .gp-profile-stats {
      width: 100%;
      margin-top: 20px;
      padding-top: 16px;
      border-top: 1px solid var(--gp-border);
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
    .gp-stat-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      font-size: 0.8125rem;
      color: var(--gp-muted);
    }
    .gp-section-title {
      font-size: 1.0625rem;
      font-weight: 700;
      color: var(--gp-heading);
      margin-bottom: 16px;
    }
    .gp-section-desc {
      font-size: 0.875rem;
      color: var(--gp-muted);
      margin-top: -10px;
      margin-bottom: 16px;
    }
    .gp-form-grid {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 14px;
    }
    .gp-form-actions {
      margin-top: 20px;
      display: flex;
      justify-content: flex-end;
    }
    .gp-password-card {
      max-width: 520px;
    }
    .gp-password-form {
      display: flex;
      flex-direction: column;
      gap: 14px;
    }
    @media (max-width: 900px) {
      .gp-profile-grid { grid-template-columns: 1fr; }
    }
    @media (max-width: 640px) {
      .gp-form-grid { grid-template-columns: 1fr; }
    }
  `]
})
export class MemberProfileComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  private readonly auth = inject(AuthService);
  private readonly toast = inject(ToastService);

  activeTab = signal<'profile' | 'password'>('profile');
  loading = signal(true);
  error = signal<string | null>(null);
  savingProfile = signal(false);
  savingPassword = signal(false);
  passwordError = signal<string | null>(null);
  profile = signal<MemberDto | null>(null);

  form: {
    fullName: string;
    phone: string;
    gender: GenderType | '';
    dateOfBirth: string;
    address: string;
    emergencyContactName: string;
    emergencyContactPhone: string;
    heightCm: number | null;
    weightKg: number | null;
  } = {
    fullName: '',
    phone: '',
    gender: '',
    dateOfBirth: '',
    address: '',
    emergencyContactName: '',
    emergencyContactPhone: '',
    heightCm: null,
    weightKg: null
  };

  pwdForm = {
    currentPassword: '',
    newPassword: '',
    confirmPassword: ''
  };

  ngOnInit(): void {
    this.loadProfile();
  }

  loadProfile(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getMyMemberProfile()
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (m) => {
          this.profile.set(m);
          this.form = {
            fullName: m.fullName || '',
            phone: m.phone || '',
            gender: m.gender || '',
            dateOfBirth: m.dateOfBirth || '',
            address: m.address || '',
            emergencyContactName: m.emergencyContactName || '',
            emergencyContactPhone: m.emergencyContactPhone || '',
            heightCm: m.heightCm,
            weightKg: m.weightKg
          };
        },
        error: (err) => {
          this.error.set(err?.error?.message || 'Không thể tải thông tin hội viên.');
        }
      });
  }

  saveProfile(): void {
    if (!this.form.fullName.trim()) {
      this.toast.warning('Thiếu thông tin', 'Họ và tên không được để trống.');
      return;
    }

    this.savingProfile.set(true);
    this.gymApi
      .updateMyMemberProfile({
        fullName: this.form.fullName.trim(),
        phone: this.form.phone.trim() || null,
        gender: (this.form.gender || null) as GenderType | null,
        dateOfBirth: this.form.dateOfBirth || null,
        address: this.form.address.trim() || null,
        emergencyContactName: this.form.emergencyContactName.trim() || null,
        emergencyContactPhone: this.form.emergencyContactPhone.trim() || null,
        heightCm: this.form.heightCm || null,
        weightKg: this.form.weightKg || null
      })
      .pipe(finalize(() => this.savingProfile.set(false)))
      .subscribe({
        next: (updated) => {
          this.profile.set(updated);
          this.auth.fetchMe().subscribe();
          this.toast.success('Đã cập nhật hồ sơ', 'Thông tin cá nhân của bạn đã được lưu.');
        },
        error: (err) => {
          this.toast.error('Cập nhật thất bại', err?.error?.message || 'Vui lòng kiểm tra lại dữ liệu.');
        }
      });
  }

  submitChangePassword(): void {
    this.passwordError.set(null);
    if (!this.pwdForm.currentPassword || !this.pwdForm.newPassword) {
      this.passwordError.set('Vui lòng nhập mật khẩu hiện tại và mật khẩu mới.');
      return;
    }
    if (this.pwdForm.newPassword.length < 6) {
      this.passwordError.set('Mật khẩu mới phải có ít nhất 6 ký tự.');
      return;
    }
    if (this.pwdForm.newPassword !== this.pwdForm.confirmPassword) {
      this.passwordError.set('Xác nhận mật khẩu mới không khớp.');
      return;
    }

    this.savingPassword.set(true);
    this.auth
      .changePassword(this.pwdForm.currentPassword, this.pwdForm.newPassword)
      .pipe(finalize(() => this.savingPassword.set(false)))
      .subscribe({
        next: () => {
          this.pwdForm = { currentPassword: '', newPassword: '', confirmPassword: '' };
          this.toast.success('Đổi mật khẩu thành công', 'Mật khẩu của bạn đã được cập nhật.');
        },
        error: (err) => {
          this.passwordError.set(err?.error?.message || 'Không thể đổi mật khẩu. Kiểm tra lại mật khẩu hiện tại.');
        }
      });
  }

  initials(): string {
    const name = this.profile()?.fullName || 'HV';
    const parts = name.trim().split(/\s+/);
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }
}
