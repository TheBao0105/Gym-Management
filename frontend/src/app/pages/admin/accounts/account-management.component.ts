import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { AccountStatus, UserDto } from '../../../core/models/api.models';
import { UserRole } from '../../../core/models/gym.model';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-account-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, TranslatePipe],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'user.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'user.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" *ngIf="activeTab() === 'users'" (click)="openCreateModal()">
          {{ 'user.addBtn' | t }}
        </button>
      </div>

      <div class="gp-tabs" style="margin-bottom: 18px;">
        <button type="button" class="gp-tab" [class.active]="activeTab() === 'users'" (click)="activeTab.set('users')">
          {{ 'user.tabUsers' | t }}
        </button>
        <button type="button" class="gp-tab" [class.active]="activeTab() === 'security'" (click)="activeTab.set('security')">
          {{ 'user.tabSecurity' | t }}
        </button>
      </div>

      <!-- TAB 1: USERS -->
      <ng-container *ngIf="activeTab() === 'users'">
        <div class="gp-card gp-card-pad" style="margin-bottom: 18px;">
          <div class="gp-toolbar">
            <div class="gp-search-box">
              <input
                type="text"
                class="gp-input"
                [(ngModel)]="keyword"
                (keyup.enter)="search()"
                [placeholder]="'user.searchPlaceholder' | t"
              />
            </div>
            <select class="gp-select" style="width: 160px;" [(ngModel)]="roleFilter" (change)="search()">
              <option value="">{{ 'common.allRoles' | t }}</option>
              <option value="ADMIN">ADMIN</option>
              <option value="EMPLOYEE">EMPLOYEE</option>
              <option value="MEMBER">MEMBER</option>
            </select>
            <select class="gp-select" style="width: 160px;" [(ngModel)]="statusFilter" (change)="search()">
              <option value="">{{ 'common.allStatuses' | t }}</option>
              <option value="ACTIVE">{{ 'user.statusActiveOpt' | t }}</option>
              <option value="LOCKED">{{ 'user.statusLockedOpt' | t }}</option>
            </select>
            <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
          </div>
        </div>

        <div class="gp-card gp-state-box" *ngIf="loading()">
          <div class="gp-spinner"></div>
          <h3>{{ 'user.loading' | t }}</h3>
        </div>

        <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
          <h3>{{ 'user.errorTitle' | t }}</h3>
          <p>{{ error() }}</p>
          <button type="button" class="btn btn-primary" (click)="loadUsers()">{{ 'common.retry' | t }}</button>
        </div>

        <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && users().length === 0">
          <h3>{{ 'user.emptyTitle' | t }}</h3>
        </div>

        <div class="gp-card" *ngIf="!loading() && !error() && users().length > 0">
          <div class="gp-table-wrap">
            <table class="gp-table">
              <thead>
                <tr>
                  <th>{{ 'user.colNameEmail' | t }}</th>
                  <th>{{ 'user.colPhone' | t }}</th>
                  <th>{{ 'user.colRole' | t }}</th>
                  <th>{{ 'common.status' | t }}</th>
                  <th>{{ 'user.colLastLogin' | t }}</th>
                  <th class="text-right">{{ 'common.actions' | t }}</th>
                </tr>
              </thead>
              <tbody>
                <tr *ngFor="let u of users()">
                  <td>
                    <div class="gp-cell-title">{{ u.fullName }}</div>
                    <div class="gp-cell-sub">{{ u.email }}</div>
                  </td>
                  <td class="tabular-nums">{{ u.phone || '—' }}</td>
                  <td>
                    <span class="gp-badge" [ngClass]="roleBadge(u.role)">{{ u.role }}</span>
                  </td>
                  <td>
                    <span class="gp-badge" [ngClass]="u.status === 'ACTIVE' ? 'gp-badge-success' : 'gp-badge-danger'">
                      {{ (u.status === 'ACTIVE' ? 'user.statusActive' : 'user.statusLocked') | t }}
                    </span>
                  </td>
                  <td class="tabular-nums">{{ u.lastLoginAt ? formatDateTime(u.lastLoginAt) : ('user.neverLoggedIn' | t) }}</td>
                  <td class="text-right">
                    <div class="gp-row-actions">
                      <button type="button" class="btn btn-secondary btn-sm" (click)="openEditModal(u)">{{ 'common.edit' | t }}</button>
                      <button
                        type="button"
                        class="btn btn-sm"
                        [ngClass]="u.status === 'ACTIVE' ? 'btn-danger' : 'btn-primary'"
                        (click)="toggleLock(u)"
                      >
                        {{ (u.status === 'ACTIVE' ? 'user.lockBtn' : 'user.unlockBtn') | t }}
                      </button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>

          <app-pagination
            [page]="page()"
            [size]="size"
            [totalElements]="totalElements()"
            [totalPages]="totalPages()"
            (pageChange)="onPageChange($event)"
          ></app-pagination>
        </div>
      </ng-container>

      <!-- TAB 2: PROFILE & CHANGE PASSWORD -->
      <div class="gp-card gp-card-pad" style="max-width:520px;" *ngIf="activeTab() === 'security'">
        <h3 style="font-size:1.05rem;font-weight:700;color:var(--gp-heading);margin-bottom:6px;">
          {{ 'settings.adminAccountInfo' | t }}
        </h3>
        <p style="font-size:0.875rem;color:var(--gp-muted);margin-bottom:16px;">
          {{ auth.currentUser()?.fullName }} · {{ auth.currentUser()?.email }}
        </p>

        <div class="gp-alert gp-alert-danger" *ngIf="displayPwdError()" style="margin-bottom:14px;">
          {{ displayPwdError() }}
        </div>

        <form (ngSubmit)="submitChangePassword()" style="display:flex;flex-direction:column;gap:14px;">
          <div class="gp-field">
            <label class="gp-label">{{ 'settings.currentPasswordLabel' | t }}</label>
            <input type="password" class="gp-input" [(ngModel)]="pwdForm.currentPassword" name="currentPassword" required />
          </div>
          <div class="gp-field">
            <label class="gp-label">{{ 'settings.newPasswordLabel' | t }}</label>
            <input type="password" class="gp-input" [(ngModel)]="pwdForm.newPassword" name="newPassword" required />
          </div>
          <div class="gp-field">
            <label class="gp-label">{{ 'settings.confirmPasswordLabel' | t }}</label>
            <input type="password" class="gp-input" [(ngModel)]="pwdForm.confirmPassword" name="confirmPassword" required />
          </div>
          <div style="display:flex;justify-content:flex-end;">
            <button type="submit" class="btn btn-primary" [disabled]="savingPwd()">
              {{ (savingPwd() ? 'common.updating' : 'settings.changePasswordBtn') | t }}
            </button>
          </div>
        </form>
      </div>

      <!-- Create / Edit User Modal -->
      <div class="gp-modal-backdrop" *ngIf="modalOpen()" (click)="closeModal()">
        <div class="gp-modal" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ (editingUser() ? 'user.editModalTitle' : 'user.createModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModal()">✕</button>
          </div>
          <form (ngSubmit)="saveUser()">
            <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
              <div class="gp-field">
                <label class="gp-label">{{ 'member.fullNameLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="userForm.fullName" name="fullName" required />
              </div>
              <div class="gp-field" *ngIf="!editingUser()">
                <label class="gp-label">{{ 'member.emailLabel' | t }}</label>
                <input type="email" class="gp-input" [(ngModel)]="userForm.email" name="email" required />
              </div>
              <div class="gp-field" *ngIf="!editingUser()">
                <label class="gp-label">{{ 'user.passwordLabel' | t }}</label>
                <input type="password" class="gp-input" [(ngModel)]="userForm.password" name="password" required />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'member.phoneLabel' | t }}</label>
                <input type="tel" class="gp-input" [(ngModel)]="userForm.phone" name="phone" />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'user.roleLabel' | t }}</label>
                <select class="gp-select" [(ngModel)]="userForm.role" name="role">
                  <option value="ADMIN">{{ 'user.roleAdminOpt' | t }}</option>
                  <option value="EMPLOYEE">{{ 'user.roleEmployeeOpt' | t }}</option>
                  <option value="MEMBER">{{ 'user.roleMemberOpt' | t }}</option>
                </select>
              </div>
            </div>
            <div class="gp-modal-footer">
              <button type="button" class="btn btn-secondary" (click)="closeModal()">{{ 'common.cancel' | t }}</button>
              <button type="submit" class="btn btn-primary" [disabled]="submitting()">
                {{ (submitting() ? 'common.saving' : (editingUser() ? 'common.saveUpdate' : 'user.createSubmit')) | t }}
              </button>
            </div>
          </form>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; }
    .text-right { text-align: right; }
  `]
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
