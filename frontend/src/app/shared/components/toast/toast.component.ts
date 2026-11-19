import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ToastService } from '../../../core/services/toast.service';

@Component({
  selector: 'app-toast',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="toast-container" *ngIf="toastService.toasts().length > 0">
      <div 
        *ngFor="let toast of toastService.toasts()" 
        class="toast-item"
        [ngClass]="'toast-' + toast.type"
      >
        <div class="toast-icon">
          <span *ngIf="toast.type === 'success'">✓</span>
          <span *ngIf="toast.type === 'error'">✕</span>
          <span *ngIf="toast.type === 'warning'">⚠️</span>
          <span *ngIf="toast.type === 'info'">ℹ️</span>
        </div>
        <div class="toast-content">
          <div class="toast-title">{{ toast.title }}</div>
          <div class="toast-message">{{ toast.message }}</div>
        </div>
        <button class="toast-close" (click)="toastService.remove(toast.id)" aria-label="Đóng">✕</button>
      </div>
    </div>
  `,
  styles: [`
    .toast-container {
      position: fixed;
      top: 24px;
      right: 24px;
      z-index: 9999;
      display: flex;
      flex-direction: column;
      gap: 12px;
      max-width: 420px;
      pointer-events: none;
    }
    .toast-item {
      pointer-events: auto;
      display: flex;
      align-items: flex-start;
      gap: 12px;
      padding: 14px 18px;
      border-radius: 12px;
      background: #0f182c;
      border: 1px solid rgba(255, 255, 255, 0.12);
      box-shadow: 0 15px 35px rgba(0, 0, 0, 0.5);
      animation: slideIn 0.3s cubic-bezier(0.16, 1, 0.3, 1);
      color: #f1f5f9;
    }
    .toast-success {
      border-color: rgba(34, 197, 94, 0.4);
      background: linear-gradient(135deg, #0b1c1e 0%, #0c2018 100%);
    }
    .toast-success .toast-icon {
      color: #22c55e;
      background: rgba(34, 197, 94, 0.15);
    }
    .toast-error {
      border-color: rgba(239, 68, 68, 0.4);
      background: linear-gradient(135deg, #220f14 0%, #1c0e12 100%);
    }
    .toast-error .toast-icon {
      color: #ef4444;
      background: rgba(239, 68, 68, 0.15);
    }
    .toast-warning {
      border-color: rgba(245, 158, 11, 0.4);
      background: linear-gradient(135deg, #221a0a 0%, #1c1508 100%);
    }
    .toast-warning .toast-icon {
      color: #f59e0b;
      background: rgba(245, 158, 11, 0.15);
    }
    .toast-info {
      border-color: rgba(59, 130, 246, 0.4);
      background: linear-gradient(135deg, #0d1a2d 0%, #0b1526 100%);
    }
    .toast-info .toast-icon {
      color: #3b82f6;
      background: rgba(59, 130, 246, 0.15);
    }
    .toast-icon {
      width: 28px;
      height: 28px;
      border-radius: 50%;
      display: flex;
      align-items: center;
      justify-content: center;
      font-weight: bold;
      font-size: 0.85rem;
      flex-shrink: 0;
    }
    .toast-content {
      flex: 1;
    }
    .toast-title {
      font-weight: 700;
      font-size: 0.9rem;
      margin-bottom: 2px;
    }
    .toast-message {
      font-size: 0.82rem;
      color: #94a3b8;
      line-height: 1.4;
    }
    .toast-close {
      background: transparent;
      border: none;
      color: #64748b;
      cursor: pointer;
      font-size: 0.9rem;
      padding: 0 4px;
      transition: color 0.2s;
    }
    .toast-close:hover {
      color: #fff;
    }
    @keyframes slideIn {
      from { transform: translateX(50px); opacity: 0; }
      to { transform: translateX(0); opacity: 1; }
    }
  `]
})
export class ToastComponent {
  toastService = inject(ToastService);
}
