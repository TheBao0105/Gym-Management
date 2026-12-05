import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { I18nService } from '../../core/services/i18n.service';
import { ToastService } from '../../core/services/toast.service';
import { LangSwitcherComponent } from '../../shared/components/lang-switcher/lang-switcher.component';
import { ToastComponent } from '../../shared/components/toast/toast.component';
import { TranslatePipe } from '../../shared/pipes/translate.pipe';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, LangSwitcherComponent, ToastComponent, TranslatePipe],
  template: `
    <div class="gp-auth-shell">
      <div class="gp-register-card">
        <div class="gp-register-topbar">
          <app-lang-switcher></app-lang-switcher>
        </div>

        <div class="gp-register-header">
          <div class="gp-brand-badge">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M6.5 6.5v11M17.5 6.5v11M3 9.5v5M21 9.5v5M6.5 12h11" />
            </svg>
          </div>
          <h1>{{ 'auth.registerTitle' | t }}</h1>
          <p>{{ 'auth.registerSubtitle' | t }}</p>
        </div>

        <div class="gp-alert gp-alert-danger" *ngIf="displayError()" style="margin-bottom: 16px;">
          <span>{{ displayError() }}</span>
        </div>

        <form (ngSubmit)="onSubmit()" class="gp-register-form">
          <div class="gp-field">
            <label class="gp-label" for="regName">{{ 'auth.fullNameLabel' | t }}</label>
            <input
              id="regName"
              type="text"
              class="gp-input"
              [(ngModel)]="fullName"
              name="fullName"
              [placeholder]="'auth.fullNamePlaceholder' | t"
              required
            />
          </div>

          <div class="gp-two-col">
            <div class="gp-field">
              <label class="gp-label" for="regEmail">{{ 'auth.regEmailLabel' | t }}</label>
              <input
                id="regEmail"
                type="email"
                class="gp-input"
                [(ngModel)]="email"
                name="email"
                [placeholder]="'auth.regEmailPlaceholder' | t"
                autocomplete="email"
                required
              />
            </div>

            <div class="gp-field">
              <label class="gp-label" for="regPhone">{{ 'auth.phoneLabel' | t }}</label>
              <input
                id="regPhone"
                type="tel"
                class="gp-input"
                [(ngModel)]="phone"
                name="phone"
                [placeholder]="'auth.phonePlaceholder' | t"
                required
              />
            </div>
          </div>

          <div class="gp-field">
            <label class="gp-label" for="regPassword">{{ 'auth.regPasswordLabel' | t }}</label>
            <div class="gp-password-wrap">
              <input
                id="regPassword"
                [type]="showPassword() ? 'text' : 'password'"
                class="gp-input"
                [(ngModel)]="password"
                name="password"
                [placeholder]="'auth.passwordMinPlaceholder' | t"
                autocomplete="new-password"
                required
              />
              <button
                type="button"
                class="gp-eye-btn"
                (click)="showPassword.set(!showPassword())"
                [attr.aria-label]="(showPassword() ? 'auth.hidePasswordAria' : 'auth.showPasswordAria') | t"
              >
                {{ (showPassword() ? 'auth.hidePassword' : 'auth.showPassword') | t }}
              </button>
            </div>
          </div>

          <div class="gp-benefits-box">
            <div>{{ 'auth.benefitQr' | t }}</div>
            <div>{{ 'auth.benefitVietQr' | t }}</div>
            <div>{{ 'auth.benefitAi' | t }}</div>
          </div>

          <button type="submit" class="btn btn-primary btn-lg gp-submit-btn" [disabled]="isSubmitting()">
            <span class="gp-spinner" *ngIf="isSubmitting()" style="border-top-color:#fff;border-color:rgba(255,255,255,0.3);"></span>
            <span>{{ (isSubmitting() ? 'auth.creatingAccount' : 'auth.createMemberAccount') | t }}</span>
          </button>
        </form>

        <div class="gp-register-footer">
          {{ 'auth.hasAccount' | t }}
          <a routerLink="/login" class="gp-footer-link">{{ 'auth.loginHere' | t }}</a>
        </div>
      </div>
      <app-toast></app-toast>
    </div>
  `,
  styles: [`
    .gp-auth-shell {
      min-height: 100vh;
      background: #f8fafc;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 24px;
    }

    .gp-register-card {
      width: 100%;
      max-width: 520px;
      background: #ffffff;
      border: 1px solid var(--gp-border);
      border-radius: 16px;
      padding: 36px 32px;
      box-shadow: 0 12px 32px rgba(16, 24, 39, 0.08);
    }

    .gp-register-topbar {
      display: flex;
      justify-content: flex-end;
      margin-bottom: 8px;
    }

    .gp-register-header {
      text-align: center;
      margin-bottom: 24px;
    }

    .gp-brand-badge {
      width: 44px;
      height: 44px;
      border-radius: 12px;
      background: #2563eb;
      color: #ffffff;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      margin-bottom: 12px;
    }

    .gp-brand-badge svg {
      width: 22px;
      height: 22px;
    }

    .gp-register-header h1 {
      font-size: 1.375rem;
      font-weight: 700;
      color: var(--gp-heading);
    }

    .gp-register-header p {
      font-size: 0.875rem;
      color: var(--gp-muted);
      margin-top: 6px;
    }

    .gp-register-form {
      display: flex;
      flex-direction: column;
      gap: 14px;
    }

    .gp-two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 12px;
    }

    .gp-password-wrap {
      position: relative;
      display: flex;
      align-items: center;
    }

    .gp-password-wrap .gp-input {
      padding-right: 60px;
    }

    .gp-eye-btn {
      position: absolute;
      right: 10px;
      background: transparent;
      border: none;
      color: var(--gp-muted);
      font-size: 0.75rem;
      font-weight: 600;
      cursor: pointer;
      padding: 4px 6px;
    }

    .gp-benefits-box {
      background: var(--gp-primary-soft);
      border: 1px solid var(--gp-primary-border);
      color: var(--gp-primary-dark);
      border-radius: 10px;
      padding: 12px 14px;
      font-size: 0.8125rem;
      line-height: 1.65;
    }

    .gp-submit-btn {
      width: 100%;
      margin-top: 4px;
    }

    .gp-register-footer {
      margin-top: 22px;
      padding-top: 16px;
      border-top: 1px solid var(--gp-border);
      text-align: center;
      font-size: 0.875rem;
      color: var(--gp-muted);
    }

    .gp-footer-link {
      color: var(--gp-primary);
      font-weight: 600;
      text-decoration: none;
      margin-left: 4px;
    }

    @media (max-width: 640px) {
      .gp-register-card {
        padding: 28px 20px;
      }
      .gp-two-col {
        grid-template-columns: 1fr;
      }
    }
  `]
})
export class RegisterComponent {
  readonly auth = inject(AuthService);
  readonly toast = inject(ToastService);
  readonly i18n = inject(I18nService);

  fullName = '';
  email = '';
  phone = '';
  password = '';
  showPassword = signal(false);
  isSubmitting = signal(false);
  errorKey = signal<string | null>(null);
  errorMessage = signal<string | null>(null);

  displayError(): string | null {
    const key = this.errorKey();
    if (key) return this.i18n.t(key);
    return this.errorMessage();
  }

  onSubmit(): void {
    this.errorKey.set(null);
    this.errorMessage.set(null);
    if (!this.fullName.trim() || !this.email.trim() || !this.phone.trim() || !this.password) {
      this.errorKey.set('validation.registerRequired');
      return;
    }
    if (this.password.length < 6) {
      this.errorKey.set('validation.passwordMin6');
      return;
    }

    this.isSubmitting.set(true);
    this.auth
      .register({
        fullName: this.fullName.trim(),
        email: this.email.trim(),
        phone: this.phone.trim(),
        password: this.password
      })
      .subscribe({
        next: (user) => {
          this.isSubmitting.set(false);
          this.toast.success(
            this.i18n.t('auth.registerSuccessTitle'),
            this.i18n.t('auth.registerSuccessMsg', { name: user.fullName })
          );
        },
        error: (err) => {
          this.isSubmitting.set(false);
          if (err?.error?.message) {
            this.errorMessage.set(err.error.message);
          } else {
            this.errorKey.set('auth.registerFailedFallback');
          }
        }
      });
  }
}
