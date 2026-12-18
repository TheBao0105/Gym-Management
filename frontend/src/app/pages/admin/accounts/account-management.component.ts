import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { AccountStatus, UserDto, UserRole } from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-account-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, TranslatePipe],
  templateUrl: './account-management.component.html',
  styleUrl: './account-management.component.scss'
})
export class AccountManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  activeTab = signal<'users' | 'security'>('users');
  users = signal<UserDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  roleFilter: UserRole | '' = '';
  statusFilter: AccountStatus | '' = '';

  modalOpen = signal(false);
  editingUser = signal<UserDto | null>(null);
  userForm: {
    fullName: string;
    email: string;
    password: string;
    phone: string;
    role: UserRole;
  } = { fullName: '', email: '', password: '', phone: '', role: 'EMPLOYEE' };

  pwdForm = { currentPassword: '', newPassword: '', confirmPassword: '' };
  savingPwd = signal(false);
  pwdErrorKey = signal<string | null>(null);
  pwdError = signal<string | null>(null);

  ngOnInit(): void {
    this.loadUsers();
  }

  loadUsers(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getUsers({
        keyword: this.keyword.trim() || undefined,
        role: this.roleFilter || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.users.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('user.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadUsers();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadUsers();
  }

  openCreateModal(): void {
    this.editingUser.set(null);
    this.userForm = { fullName: '', email: '', password: '', phone: '', role: 'EMPLOYEE' };
    this.modalOpen.set(true);
  }

  openEditModal(u: UserDto): void {
    this.editingUser.set(u);
    this.userForm = { fullName: u.fullName, email: u.email, password: '', phone: u.phone || '', role: u.role };
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) this.modalOpen.set(false);
  }

  saveUser(): void {
    if (!this.userForm.fullName.trim()) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.fullNameRequired'));
      return;
    }

    this.submitting.set(true);
    const editing = this.editingUser();
    if (editing) {
      this.gymApi
        .updateUser(editing.id, {
          fullName: this.userForm.fullName.trim(),
          phone: this.userForm.phone.trim() || null
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            if (this.userForm.role !== editing.role) {
              this.gymApi.updateUserRole(editing.id, this.userForm.role).subscribe({
                next: () => {
                  this.modalOpen.set(false);
                  this.toast.success(this.i18n.t('user.toastUpdatedWithRole'));
                  this.loadUsers();
                }
              });
            } else {
              this.modalOpen.set(false);
              this.toast.success(this.i18n.t('user.toastUpdated'));
              this.loadUsers();
            }
          },
          error: (err) => this.toast.error(this.i18n.t('notification.updateFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
        });
    } else {
      if (!this.userForm.email.trim() || this.userForm.password.length < 6) {
        this.submitting.set(false);
        this.toast.warning(this.i18n.t('validation.invalidDataTitle'), this.i18n.t('validation.emailAndPasswordMin6'));
        return;
      }
      this.gymApi
        .createUser({
          fullName: this.userForm.fullName.trim(),
          email: this.userForm.email.trim(),
          password: this.userForm.password,
          phone: this.userForm.phone.trim() || undefined,
          role: this.userForm.role
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('user.toastCreated'));
            this.loadUsers();
          },
          error: (err) => this.toast.error(this.i18n.t('user.toastCreateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    }
  }

  toggleLock(u: UserDto): void {
    const next: AccountStatus = u.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE';
    this.gymApi.updateUserStatus(u.id, next).subscribe({
      next: () => {
        this.toast.success(this.i18n.t(next === 'LOCKED' ? 'user.toastLocked' : 'user.toastUnlocked'));
        this.loadUsers();
      },
      error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  displayPwdError(): string | null {
    const key = this.pwdErrorKey();
    return key ? this.i18n.t(key) : this.pwdError();
  }

  submitChangePassword(): void {
    this.pwdErrorKey.set(null);
    this.pwdError.set(null);
    if (!this.pwdForm.currentPassword || this.pwdForm.newPassword.length < 6) {
      this.pwdErrorKey.set('validation.currentAndNewPasswordMin6');
      return;
    }
    if (this.pwdForm.newPassword !== this.pwdForm.confirmPassword) {
      this.pwdErrorKey.set('validation.passwordMismatch');
      return;
    }
    this.savingPwd.set(true);
    this.auth
      .changePassword(this.pwdForm.currentPassword, this.pwdForm.newPassword)
      .pipe(finalize(() => this.savingPwd.set(false)))
      .subscribe({
        next: () => {
          this.pwdForm = { currentPassword: '', newPassword: '', confirmPassword: '' };
          this.toast.success(this.i18n.t('settings.toastPasswordChangedShort'));
        },
        error: (err) => {
          if (err?.error?.message) {
            this.pwdError.set(err.error.message);
          } else {
            this.pwdErrorKey.set('validation.wrongCurrentPasswordFallback');
          }
        }
      });
  }

  roleBadge(r: UserRole): string {
    if (r === 'ADMIN') return 'gp-badge-info';
    if (r === 'EMPLOYEE') return 'gp-badge-warning';
    return 'gp-badge-neutral';
  }

  formatDateTime(iso: string): string {
    return this.i18n.formatDateTime(iso);
  }
}
