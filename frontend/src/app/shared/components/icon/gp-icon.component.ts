import { Component, input } from '@angular/core';
import { CommonModule } from '@angular/common';

export type GpIconName =
  | 'overview'
  | 'users'
  | 'employees'
  | 'dumbbell'
  | 'package'
  | 'membership'
  | 'payments'
  | 'analytics'
  | 'settings'
  | 'calendar'
  | 'bookings'
  | 'qr'
  | 'rooms'
  | 'sparkles'
  | 'home'
  | 'history'
  | 'user'
  | 'logout'
  | 'menu'
  | 'close'
  | 'trend-up'
  | 'trend-down'
  | 'clock'
  | 'map-pin'
  | 'award'
  | 'activity'
  | 'revenue'
  | 'arrow-right'
  | 'refresh';

@Component({
  selector: 'app-gp-icon',
  standalone: true,
  imports: [CommonModule],
  styles: [`
    :host {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      line-height: 0;
      flex-shrink: 0;
    }
    svg {
      display: block;
    }
  `],
  template: `
    <svg
      [attr.width]="size()"
      [attr.height]="size()"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      [attr.stroke-width]="strokeWidth()"
      stroke-linecap="round"
      stroke-linejoin="round"
      aria-hidden="true"
      [ngSwitch]="name()"
    >
      <!-- Overview / Dashboard Grid -->
      <ng-container *ngSwitchCase="'overview'">
        <rect x="3" y="3" width="7" height="7" rx="1.8" />
        <rect x="14" y="3" width="7" height="7" rx="1.8" />
        <rect x="14" y="14" width="7" height="7" rx="1.8" />
        <rect x="3" y="14" width="7" height="7" rx="1.8" />
      </ng-container>

      <!-- Members / Users -->
      <ng-container *ngSwitchCase="'users'">
        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
        <circle cx="9" cy="7" r="4" />
        <path d="M22 21v-2a4 4 0 0 0-3-3.87" />
        <path d="M16 3.13a4 4 0 0 1 0 7.75" />
      </ng-container>

      <!-- Employees / Staff Badge -->
      <ng-container *ngSwitchCase="'employees'">
        <rect x="3" y="4" width="18" height="16" rx="2.5" />
        <circle cx="9" cy="11" r="2.5" />
        <path d="M6 17c.6-1.6 1.8-2.4 3-2.4s2.4.8 3 2.4" />
        <path d="M15 9.5h3" />
        <path d="M15 13.5h3" />
      </ng-container>

      <!-- Trainers / Dumbbell -->
      <ng-container *ngSwitchCase="'dumbbell'">
        <path d="M6.5 6.5v11" />
        <path d="M17.5 6.5v11" />
        <path d="M3.5 9v6" />
        <path d="M20.5 9v6" />
        <path d="M6.5 12h11" />
      </ng-container>

      <!-- Packages / Box -->
      <ng-container *ngSwitchCase="'package'">
        <path d="M16.5 9.4 7.55 4.24" />
        <path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z" />
        <polyline points="3.29 7 12 12 20.71 7" />
        <line x1="12" y1="22" x2="12" y2="12" />
      </ng-container>

      <!-- Memberships / ID Card Check -->
      <ng-container *ngSwitchCase="'membership'">
        <rect x="2.5" y="5" width="19" height="14" rx="2.5" />
        <line x1="2.5" y1="9.5" x2="21.5" y2="9.5" />
        <path d="m14.5 14.2 1.6 1.6 3-3" />
        <line x1="6.5" y1="14.5" x2="10.5" y2="14.5" />
      </ng-container>

      <!-- Payments / Credit Card -->
      <ng-container *ngSwitchCase="'payments'">
        <rect x="2.5" y="5" width="19" height="14" rx="2.5" />
        <line x1="2.5" y1="10" x2="21.5" y2="10" />
        <line x1="6.5" y1="15" x2="10" y2="15" />
      </ng-container>

      <!-- Analytics / Bar Chart -->
      <ng-container *ngSwitchCase="'analytics'">
        <line x1="18" y1="20" x2="18" y2="10" />
        <line x1="12" y1="20" x2="12" y2="4" />
        <line x1="6" y1="20" x2="6" y2="14" />
      </ng-container>

      <!-- Settings / Sliders-Gear -->
      <ng-container *ngSwitchCase="'settings'">
        <circle cx="12" cy="12" r="3" />
        <path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.77 1.02 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" />
      </ng-container>

      <!-- Calendar / Schedule -->
      <ng-container *ngSwitchCase="'calendar'">
        <rect x="3" y="4" width="18" height="18" rx="2.5" />
        <line x1="16" y1="2.5" x2="16" y2="6" />
        <line x1="8" y1="2.5" x2="8" y2="6" />
        <line x1="3" y1="9.5" x2="21" y2="9.5" />
      </ng-container>

      <!-- Bookings / Ticket Check -->
      <ng-container *ngSwitchCase="'bookings'">
        <path d="M9 11.5 11 13.5 15.5 9" />
        <rect x="3" y="4" width="18" height="16" rx="2.5" />
      </ng-container>

      <!-- QR Code -->
      <ng-container *ngSwitchCase="'qr'">
        <rect x="3" y="3" width="7" height="7" rx="1.2" />
        <rect x="14" y="3" width="7" height="7" rx="1.2" />
        <rect x="3" y="14" width="7" height="7" rx="1.2" />
        <path d="M14 14h3v3h-3z" />
        <path d="M18 18h3v3h-3z" />
        <path d="M14 19h2v2h-2z" />
        <path d="M19 14h2v2h-2z" />
      </ng-container>

      <!-- Rooms / Building -->
      <ng-container *ngSwitchCase="'rooms'">
        <rect x="4" y="3" width="16" height="18" rx="2" />
        <path d="M9 21v-4h6v4" />
        <path d="M8 7h2" />
        <path d="M14 7h2" />
        <path d="M8 11h2" />
        <path d="M14 11h2" />
      </ng-container>

      <!-- AI Sparkles -->
      <ng-container *ngSwitchCase="'sparkles'">
        <path d="m12 3 1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z" />
        <path d="M19 16v4" />
        <path d="M17 18h4" />
      </ng-container>

      <!-- Home -->
      <ng-container *ngSwitchCase="'home'">
        <path d="m3 10 9-7 9 7v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z" />
        <polyline points="9 22 9 12 15 12 15 22" />
      </ng-container>

      <!-- History -->
      <ng-container *ngSwitchCase="'history'">
        <path d="M3 12a9 9 0 1 0 3-6.7L3 8" />
        <polyline points="3 3 3 8 8 8" />
        <polyline points="12 7 12 12 15.5 14" />
      </ng-container>

      <!-- User -->
      <ng-container *ngSwitchCase="'user'">
        <path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2" />
        <circle cx="12" cy="7" r="4" />
      </ng-container>

      <!-- Logout -->
      <ng-container *ngSwitchCase="'logout'">
        <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
        <polyline points="16 17 21 12 16 7" />
        <line x1="21" y1="12" x2="9" y2="12" />
      </ng-container>

      <!-- Menu -->
      <ng-container *ngSwitchCase="'menu'">
        <line x1="4" y1="6" x2="20" y2="6" />
        <line x1="4" y1="12" x2="20" y2="12" />
        <line x1="4" y1="18" x2="20" y2="18" />
      </ng-container>

      <!-- Close -->
      <ng-container *ngSwitchCase="'close'">
        <line x1="18" y1="6" x2="6" y2="18" />
        <line x1="6" y1="6" x2="18" y2="18" />
      </ng-container>

      <!-- Trend Up -->
      <ng-container *ngSwitchCase="'trend-up'">
        <polyline points="22 7 13.5 15.5 8.5 10.5 2 17" />
        <polyline points="16 7 22 7 22 13" />
      </ng-container>

      <!-- Trend Down -->
      <ng-container *ngSwitchCase="'trend-down'">
        <polyline points="22 17 13.5 8.5 8.5 13.5 2 7" />
        <polyline points="16 17 22 17 22 11" />
      </ng-container>

      <!-- Clock -->
      <ng-container *ngSwitchCase="'clock'">
        <circle cx="12" cy="12" r="9" />
        <polyline points="12 7 12 12 15.5 14" />
      </ng-container>

      <!-- Map Pin -->
      <ng-container *ngSwitchCase="'map-pin'">
        <path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z" />
        <circle cx="12" cy="10" r="3" />
      </ng-container>

      <!-- Award / Top Trainer -->
      <ng-container *ngSwitchCase="'award'">
        <circle cx="12" cy="8" r="6" />
        <path d="M15.477 12.89 17 22l-5-3-5 3 1.523-9.11" />
      </ng-container>

      <!-- Activity / Check-in Pulse -->
      <ng-container *ngSwitchCase="'activity'">
        <polyline points="22 12 18 12 15 21 9 3 6 12 2 12" />
      </ng-container>

      <!-- Revenue / Coins -->
      <ng-container *ngSwitchCase="'revenue'">
        <line x1="12" y1="2" x2="12" y2="22" />
        <path d="M17 5H9.5a3.5 3.5 0 0 0 0 7h5a3.5 3.5 0 0 1 0 7H6" />
      </ng-container>

      <!-- Arrow Right -->
      <ng-container *ngSwitchCase="'arrow-right'">
        <line x1="5" y1="12" x2="19" y2="12" />
        <polyline points="12 5 19 12 12 19" />
      </ng-container>

      <!-- Refresh -->
      <ng-container *ngSwitchCase="'refresh'">
        <path d="M21 12a9 9 0 1 1-2.64-6.36" />
        <polyline points="21 3 21 9 15 9" />
      </ng-container>
    </svg>
  `
})
export class GpIconComponent {
  name = input.required<GpIconName>();
  size = input<number>(18);
  strokeWidth = input<number>(1.9);
}
