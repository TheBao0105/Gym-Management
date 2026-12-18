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
  templateUrl: './gp-icon.component.html',
  styleUrl: './gp-icon.component.scss'
})
export class GpIconComponent {
  name = input.required<GpIconName>();
  size = input<number>(18);
  strokeWidth = input<number>(1.9);
}
