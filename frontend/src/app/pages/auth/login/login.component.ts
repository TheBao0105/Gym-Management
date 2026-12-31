import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { AuthService, authTarget } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/ui/i18n.service';
import { ToastService } from '../../../core/services/ui/toast.service';
import { LangSwitcherComponent } from '../../../shared/components/lang-switcher/lang-switcher.component';
import { ToastComponent } from '../../../shared/components/toast/toast.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';

@Component({
  selector: 'app-login',
  imports: [CommonModule, FormsModule, RouterModule, LangSwitcherComponent, ToastComponent, TranslatePipe],
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss'
})
export class LoginComponent {
  readonly auth = inject(AuthService);
  readonly target = authTarget(inject(ActivatedRoute).snapshot.queryParamMap);
  readonly toast = inject(ToastService);
  readonly i18n = inject(I18nService);

  resetting = signal(false);
  showPassword = signal(false);
  isSubmitting = signal(false);
  errorKey = signal<string | null>(null);
  errorMessage = signal<string | null>(null);

  displayError(): string | null {
    const key = this.errorKey();
    if (key) return this.i18n.t(key);
    return this.errorMessage();
  }

  clearError(): void {
    this.errorKey.set(null);
    this.errorMessage.set(null);
  }

  toggleRecovery(form: HTMLFormElement): void {
    this.clearError();
    this.showPassword.set(false);
    for (const name of ['password', 'resetCode']) {
      const field = form.elements.namedItem(name);
      if (field instanceof HTMLInputElement) field.value = '';
    }
    this.resetting.update(v => !v);
  }

  onSubmit(form: HTMLFormElement): void {
    if (this.isSubmitting()) return;
    this.clearError();
    // Password managers can fill fields without dispatching input events.
    const fields = new FormData(form);
    const email = String(fields.get('email') ?? '').trim();
    const password = String(fields.get('password') ?? '');
    if (!email || !password) {
      this.errorKey.set('validation.loginRequired');
      return;
    }

    this.isSubmitting.set(true);
    if (this.resetting()) {
      const code = String(fields.get('resetCode') ?? '').trim();
      this.auth.resetPassword(email, code, password).subscribe({
        next: () => {
          this.isSubmitting.set(false);
          this.toggleRecovery(form);
          this.toast.success(this.i18n.t('auth.resetDone'));
        },
        error: () => {
          this.isSubmitting.set(false);
          this.toast.error(this.i18n.t('auth.resetError'));
        }
      });
      return;
    }
    this.auth.login(email, password, this.target).subscribe({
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
