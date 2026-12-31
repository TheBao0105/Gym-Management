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
  selector: 'app-register',
  imports: [CommonModule, FormsModule, RouterModule, LangSwitcherComponent, ToastComponent, TranslatePipe],
  templateUrl: './register.component.html',
  styleUrl: './register.component.scss'
})
export class RegisterComponent {
  readonly auth = inject(AuthService);
  readonly target = authTarget(inject(ActivatedRoute).snapshot.queryParamMap);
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
      }, this.target)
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
