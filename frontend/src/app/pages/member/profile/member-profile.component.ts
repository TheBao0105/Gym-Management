import { I18nService } from '../../../core/services/i18n.service';
import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';
import { GenderType, MemberDto } from '../../../core/models/api.models';
import { finalize, Subscription } from 'rxjs';

@Component({
  selector: 'app-member-profile',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './member-profile.component.html',
  styleUrl: './member-profile.component.scss'
})
export class MemberProfileComponent implements OnInit {
  readonly i18n = inject(I18nService);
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

  private profileRequest?: Subscription;
  private originalForm = { ...this.form };

  private editing(): boolean {
    return (Object.keys(this.form) as (keyof typeof this.form)[])
      .some(key => this.form[key] !== this.originalForm[key]);
  }

  constructor() {
    watchGymChanges(() => {
      if (this.savingProfile() || this.editing()) return;
      if (this.profileRequest && !this.profileRequest.closed) return false;
      return this.loadProfile(true);
    });
  }

  ngOnInit(): void {
    this.loadProfile();
  }

  loadProfile(quiet = false): void {
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.profileRequest = this.gymApi
      .getMyMemberProfile()
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (m) => {
          if (quiet && (this.editing() || this.savingProfile())) return;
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
          this.originalForm = { ...this.form };
        },
        error: (err) => {
          this.error.set(err?.error?.message || this.i18n.t('profileForm.unableToLoadMemberDetails'));
        }
      });
  }

  saveProfile(): void {
    if (!this.form.fullName.trim()) {
      this.toast.warning(this.i18n.t('profileForm.missingInformation'), this.i18n.t('profileForm.fullNameIsRequired'));
      return;
    }

    this.profileRequest?.unsubscribe();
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
          this.originalForm = { ...this.form };
          this.auth.fetchMe().subscribe();
          this.toast.success(this.i18n.t('profileForm.profileUpdated'), this.i18n.t('profileForm.yourInformationHasBeenSaved'));
        },
        error: (err) => {
          this.toast.error(this.i18n.t('profileForm.updateFailed'), err?.error?.message || this.i18n.t('profileForm.pleaseCheckYourInformation'));
        }
      });
  }

  submitChangePassword(): void {
    this.passwordError.set(null);
    if (!this.pwdForm.currentPassword || !this.pwdForm.newPassword) {
      this.passwordError.set(this.i18n.t('profileForm.enterYourCurrentAndNewPasswords'));
      return;
    }
    if (this.pwdForm.newPassword.length < 6) {
      this.passwordError.set(this.i18n.t('profileForm.newPasswordMustBeAtLeastSixChara'));
      return;
    }
    if (this.pwdForm.newPassword !== this.pwdForm.confirmPassword) {
      this.passwordError.set(this.i18n.t('profileForm.passwordConfirmationDoesNotMatch'));
      return;
    }

    this.savingPassword.set(true);
    this.auth
      .changePassword(this.pwdForm.currentPassword, this.pwdForm.newPassword)
      .pipe(finalize(() => this.savingPassword.set(false)))
      .subscribe({
        next: () => {
          this.pwdForm = { currentPassword: '', newPassword: '', confirmPassword: '' };
          this.toast.success(this.i18n.t('profileForm.passwordChanged'), this.i18n.t('profileForm.yourPasswordHasBeenUpdated'));
        },
        error: (err) => {
          this.passwordError.set(err?.error?.message || this.i18n.t('profileForm.cannotChangePasswordCheckYourCur'));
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
