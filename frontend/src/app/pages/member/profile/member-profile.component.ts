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
  templateUrl: './member-profile.component.html',
  styleUrl: './member-profile.component.scss'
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
