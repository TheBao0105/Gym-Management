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
  selector: 'app-login',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, LangSwitcherComponent, ToastComponent, TranslatePipe],
  template: `
    <div class="gp-auth-shell">
      <div class="gp-auth-grid">
        <!-- Left Brand Panel -->
        <div class="gp-auth-brand-panel">
          <div class="gp-brand-top">
            <span class="gp-brand-logo-box">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                <path d="M6.5 6.5v11M17.5 6.5v11M3 9.5v5M21 9.5v5M6.5 12h11" />
              </svg>
            </span>
            <span class="gp-brand-title">GymPro</span>
          </div>

          <div class="gp-brand-copy">
            <h1>{{ 'auth.brandTitle' | t }}</h1>
            <p>
              {{ 'auth.brandSubtitle' | t }}
            </p>
          </div>

          <div class="gp-brand-highlights">
            <div class="gp-highlight-item">
              <span class="gp-hl-dot">✓</span>
              <span>{{ 'auth.highlightQr' | t }}</span>
            </div>
            <div class="gp-highlight-item">
              <span class="gp-hl-dot">✓</span>
              <span>{{ 'auth.highlightPayment' | t }}</span>
            </div>
            <div class="gp-highlight-item">
              <span class="gp-hl-dot">✓</span>
              <span>{{ 'auth.highlightAi' | t }}</span>
            </div>
          </div>
        </div>

        <!-- Right Login Form Card -->
        <div class="gp-auth-form-panel">
          <div class="gp-auth-topbar">
            <div class="gp-mobile-brand">
              <span class="gp-brand-logo-box small">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M6.5 6.5v11M17.5 6.5v11M3 9.5v5M21 9.5v5M6.5 12h11" />
                </svg>
              </span>
              <span>GymPro</span>
            </div>
            <app-lang-switcher></app-lang-switcher>
          </div>

          <div class="gp-form-header">
            <h2>{{ 'auth.loginTitle' | t }}</h2>
            <p>{{ 'auth.loginSubtitle' | t }}</p>
          </div>

          <div class="gp-alert gp-alert-danger" *ngIf="displayError()" style="margin-bottom: 16px;">
            <span>{{ displayError() }}</span>
          </div>

          <form (ngSubmit)="onSubmit()" class="gp-auth-form">
            <div class="gp-field">
              <label class="gp-label" for="loginEmail">{{ 'auth.emailLabel' | t }}</label>
              <input
                id="loginEmail"
                type="email"
                class="gp-input"
                [(ngModel)]="email"
                name="email"
                [placeholder]="'auth.emailPlaceholder' | t"
                autocomplete="email"
                required
              />
            </div>

            <div class="gp-field">
              <div class="gp-label-row">
                <label class="gp-label" for="loginPassword">{{ 'auth.passwordLabel' | t }}</label>
                <button
                  type="button"
                  class="gp-link-btn"
                  (click)="onForgotPassword()"
                >
                  {{ 'auth.forgotPassword' | t }}
                </button>
              </div>
              <div class="gp-password-wrap">
                <input
                  id="loginPassword"
                  [type]="showPassword() ? 'text' : 'password'"
                  class="gp-input"
                  [(ngModel)]="password"
                  name="password"
                  placeholder="••••••••"
                  autocomplete="current-password"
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

            <button type="submit" class="btn btn-primary btn-lg gp-submit-btn" [disabled]="isSubmitting()">
              <span class="gp-spinner" *ngIf="isSubmitting()" style="border-top-color:#fff;border-color:rgba(255,255,255,0.3);"></span>
              <span>{{ (isSubmitting() ? 'auth.signingIn' : 'auth.signIn') | t }}</span>
            </button>
          </form>

          <div class="gp-auth-footer">
            {{ 'auth.noAccount' | t }}
            <a routerLink="/register" class="gp-footer-link">{{ 'auth.registerNow' | t }}</a>
          </div>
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

    .gp-auth-grid {
      width: 100%;
      max-width: 960px;
      display: grid;
      grid-template-columns: 1.05fr 1fr;
      background: #ffffff;
      border: 1px solid var(--gp-border);
      border-radius: 16px;
      overflow: hidden;
      box-shadow: 0 12px 32px rgba(16, 24, 39, 0.08);
    }

    .gp-auth-brand-panel {
      background: #101827;
      color: #f8fafc;
      padding: 40px 36px;
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      gap: 32px;
    }

    .gp-brand-top {
      display: flex;
      align-items: center;
      gap: 12px;
    }

    .gp-brand-logo-box {
      width: 40px;
      height: 40px;
      border-radius: 10px;
      background: #2563eb;
      color: #ffffff;
      display: inline-flex;
      align-items: center;
      justify-content: center;
    }

    .gp-brand-logo-box.small {
      width: 32px;
      height: 32px;
      border-radius: 8px;
    }

    .gp-brand-logo-box svg {
      width: 22px;
      height: 22px;
    }

    .gp-brand-title {
      font-size: 1.25rem;
      font-weight: 700;
      letter-spacing: -0.02em;
    }

    .gp-brand-copy h1 {
      font-size: 1.625rem;
      font-weight: 700;
      line-height: 1.25;
      letter-spacing: -0.02em;
      color: #ffffff;
      margin-bottom: 12px;
    }

    .gp-brand-copy p {
      font-size: 0.9375rem;
      color: #94a3b8;
      line-height: 1.55;
    }

    .gp-brand-highlights {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .gp-highlight-item {
      display: flex;
      align-items: center;
      gap: 10px;
      font-size: 0.875rem;
      color: #cbd5e1;
    }

    .gp-hl-dot {
      width: 22px;
      height: 22px;
      border-radius: 50%;
      background: rgba(37, 99, 235, 0.25);
      color: #60a5fa;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      font-size: 0.75rem;
      font-weight: 700;
      flex-shrink: 0;
    }

    .gp-auth-form-panel {
      padding: 40px 36px;
      display: flex;
      flex-direction: column;
      justify-content: center;
    }

    .gp-auth-topbar {
      display: flex;
      align-items: center;
      justify-content: flex-end;
      margin-bottom: 16px;
    }

    .gp-mobile-brand {
      display: none;
      align-items: center;
      gap: 10px;
      font-size: 1.125rem;
      font-weight: 700;
      color: var(--gp-heading);
    }

    .gp-form-header {
      margin-bottom: 24px;
    }

    .gp-form-header h2 {
      font-size: 1.375rem;
      font-weight: 700;
      color: var(--gp-heading);
    }

    .gp-form-header p {
      font-size: 0.875rem;
      color: var(--gp-muted);
      margin-top: 4px;
    }

    .gp-auth-form {
      display: flex;
      flex-direction: column;
      gap: 16px;
    }

    .gp-label-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }

    .gp-link-btn {
      background: transparent;
      border: none;
      color: var(--gp-primary);
      font-size: 0.8125rem;
      font-weight: 500;
      cursor: pointer;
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
      border-radius: 6px;
    }

    .gp-eye-btn:hover {
      background: #f1f5f9;
      color: var(--gp-heading);
    }

    .gp-submit-btn {
      width: 100%;
      margin-top: 6px;
    }

    .gp-auth-footer {
      margin-top: 24px;
      padding-top: 18px;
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

    .gp-footer-link:hover {
      text-decoration: underline;
    }

    @media (max-width: 820px) {
      .gp-auth-grid {
        grid-template-columns: 1fr;
        max-width: 460px;
      }
      .gp-auth-brand-panel {
        display: none;
      }
      .gp-auth-topbar {
        justify-content: space-between;
        margin-bottom: 20px;
      }
      .gp-mobile-brand {
        display: flex;
      }
      .gp-auth-form-panel {
        padding: 32px 24px;
      }
    }
  `]
})
export class LoginComponent {
  readonly auth = inject(AuthService);
  readonly toast = inject(ToastService);
  readonly i18n = inject(I18nService);

  email = '';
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

  onForgotPassword(): void {
    this.toast.info(this.i18n.t('auth.forgotToastTitle'), this.i18n.t('auth.forgotToastMessage'));
  }

  onSubmit(): void {
    this.errorKey.set(null);
    this.errorMessage.set(null);
    if (!this.email.trim() || !this.password) {
      this.errorKey.set('validation.loginRequired');
      return;
    }

    this.isSubmitting.set(true);
    this.auth.login(this.email.trim(), this.password).subscribe({
      next: (user) => {
        this.isSubmitting.set(false);
        this.toast.success(
          this.i18n.t('auth.loginSuccessTitle'),
          this.i18n.t('auth.loginSuccessMsg', { name: user.fullName })
        );
      },
      error: (err) => {
        this.isSubmitting.set(false);
        if (err?.error?.message) {
          this.errorMessage.set(err.error.message);
        } else {
          this.errorKey.set('auth.loginFailedFallback');
        }
      }
    });
  }
}
