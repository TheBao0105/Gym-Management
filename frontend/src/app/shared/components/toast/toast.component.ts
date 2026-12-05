import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ToastService } from '../../../core/services/toast.service';
import { TranslatePipe } from '../../pipes/translate.pipe';

@Component({
  selector: 'app-toast',
  standalone: true,
  imports: [CommonModule, TranslatePipe],
  template: `
    <div class="gp-toast-container" *ngIf="toastService.toasts().length > 0">
      <div
        *ngFor="let toast of toastService.toasts()"
        class="gp-toast-item"
        [ngClass]="'gp-toast-' + toast.type"
      >
        <div class="gp-toast-icon">
          <span *ngIf="toast.type === 'success'">✓</span>
          <span *ngIf="toast.type === 'error'">✕</span>
          <span *ngIf="toast.type === 'warning'">!</span>
          <span *ngIf="toast.type === 'info'">i</span>
        </div>
        <div class="gp-toast-content">
          <div class="gp-toast-title">{{ toast.title }}</div>
          <div class="gp-toast-message" *ngIf="toast.message">{{ toast.message }}</div>
        </div>
        <button class="gp-toast-close" (click)="toastService.remove(toast.id)" [attr.aria-label]="'common.close' | t">✕</button>
      </div>
    </div>
  `,
  styles: [`
    .gp-toast-container {
      position: fixed;
      top: 20px;
      right: 20px;
      z-index: 9999;
      display: flex;
      flex-direction: column;
      gap: 10px;
      max-width: 400px;
      width: calc(100vw - 32px);
      pointer-events: none;
    }
    .gp-toast-item {
      pointer-events: auto;
      display: flex;
      align-items: flex-start;
      gap: 12px;
      padding: 14px 16px;
      border-radius: 12px;
      background: #ffffff;
      border: 1px solid var(--gp-border);
      box-shadow: 0 10px 25px rgba(16, 24, 39, 0.12);
      animation: toastSlideIn 0.22s ease;
      color: var(--gp-text);
    }
    .gp-toast-icon {
      width: 26px;
      height: 26px;
      border-radius: 50%;
      display: flex;
      align-items: center;
      justify-content: center;
      font-weight: 700;
      font-size: 0.8125rem;
      flex-shrink: 0;
    }
    .gp-toast-success { border-left: 4px solid #16a34a; }
    .gp-toast-success .gp-toast-icon { background: #dcfce7; color: #15803d; }

    .gp-toast-error { border-left: 4px solid #dc2626; }
    .gp-toast-error .gp-toast-icon { background: #fef2f2; color: #b91c1c; }

    .gp-toast-warning { border-left: 4px solid #d97706; }
    .gp-toast-warning .gp-toast-icon { background: #fffbeb; color: #b45309; }

    .gp-toast-info { border-left: 4px solid #2563eb; }
    .gp-toast-info .gp-toast-icon { background: #eff6ff; color: #1d4ed8; }

    .gp-toast-content {
      flex: 1;
      min-width: 0;
    }
    .gp-toast-title {
      font-weight: 600;
      font-size: 0.875rem;
      color: var(--gp-heading);
      line-height: 1.3;
    }
    .gp-toast-message {
      font-size: 0.8125rem;
      color: var(--gp-muted);
      margin-top: 2px;
      line-height: 1.4;
      word-break: break-word;
    }
    .gp-toast-close {
      background: transparent;
      border: none;
      color: var(--gp-subtle);
      cursor: pointer;
      font-size: 0.875rem;
      padding: 2px 4px;
      border-radius: 4px;
    }
    .gp-toast-close:hover {
      color: var(--gp-heading);
      background: #f1f5f9;
    }
    @keyframes toastSlideIn {
      from { transform: translateY(-8px); opacity: 0; }
      to { transform: translateY(0); opacity: 1; }
    }
  `]
})
export class ToastComponent {
  readonly toastService = inject(ToastService);
}
