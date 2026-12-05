import { Component, input, output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '../../pipes/translate.pipe';

@Component({
  selector: 'app-confirm-dialog',
  standalone: true,
  imports: [CommonModule, FormsModule, TranslatePipe],
  template: `
    <div class="gp-modal-backdrop" *ngIf="open()" (click)="onBackdropClick()">
      <div class="gp-modal gp-confirm-modal" (click)="$event.stopPropagation()">
        <div class="gp-modal-header">
          <div class="gp-confirm-title-wrap">
            <span class="gp-confirm-icon" [ngClass]="'icon-' + variant()">
              {{ variant() === 'danger' ? '!' : variant() === 'warning' ? '⚠' : '?' }}
            </span>
            <h3>{{ title() || ('common.confirmActionTitle' | t) }}</h3>
          </div>
          <button type="button" class="gp-modal-close" (click)="cancelled.emit()" [disabled]="loading()" [attr.aria-label]="'common.close' | t">✕</button>
        </div>

        <div class="gp-modal-body">
          <p class="gp-confirm-message">{{ message() || ('common.confirmActionMessage' | t) }}</p>

          <div class="gp-field" *ngIf="showReasonInput()" style="margin-top: 14px;">
            <label class="gp-label">{{ reasonLabel() || ('common.reasonOptional' | t) }}</label>
            <textarea
              class="gp-textarea"
              rows="2"
              [(ngModel)]="reasonText"
              [placeholder]="reasonPlaceholder() || ('common.enterReason' | t)"
            ></textarea>
          </div>
        </div>

        <div class="gp-modal-footer">
          <button type="button" class="btn btn-secondary" (click)="cancelled.emit()" [disabled]="loading()">
            {{ cancelText() || ('common.cancel' | t) }}
          </button>
          <button
            type="button"
            class="btn"
            [ngClass]="variant() === 'danger' ? 'btn-danger' : 'btn-primary'"
            [disabled]="loading() || (requireReason() && !reasonText.trim())"
            (click)="confirmAction()"
          >
            {{ loading() ? ('common.processing' | t) : (confirmText() || ('common.confirm' | t)) }}
          </button>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .gp-confirm-modal {
      max-width: 440px;
    }
    .gp-confirm-title-wrap {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .gp-confirm-icon {
      width: 28px;
      height: 28px;
      border-radius: 50%;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      font-weight: 700;
      font-size: 0.875rem;
      flex-shrink: 0;
    }
    .icon-danger {
      background: var(--gp-danger-bg);
      color: var(--gp-danger-text);
      border: 1px solid var(--gp-danger-border);
    }
    .icon-warning {
      background: var(--gp-warning-bg);
      color: var(--gp-warning-text);
      border: 1px solid var(--gp-warning-border);
    }
    .icon-primary {
      background: var(--gp-primary-soft);
      color: var(--gp-primary-dark);
      border: 1px solid var(--gp-primary-border);
    }
    .gp-confirm-message {
      color: var(--gp-text);
      font-size: 0.9375rem;
      line-height: 1.5;
    }
  `]
})
export class ConfirmDialogComponent {
  open = input<boolean>(false);
  title = input<string>('');
  message = input<string>('');
  confirmText = input<string>('');
  cancelText = input<string>('');
  variant = input<'danger' | 'warning' | 'primary'>('danger');
  loading = input<boolean>(false);
  showReasonInput = input<boolean>(false);
  requireReason = input<boolean>(false);
  reasonLabel = input<string>('');
  reasonPlaceholder = input<string>('');

  confirmed = output<string>();
  cancelled = output<void>();

  reasonText = '';

  onBackdropClick(): void {
    if (!this.loading()) {
      this.cancelled.emit();
    }
  }

  confirmAction(): void {
    const val = this.reasonText.trim();
    this.confirmed.emit(val);
    this.reasonText = '';
  }
}
