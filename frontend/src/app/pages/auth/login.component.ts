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
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss'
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
