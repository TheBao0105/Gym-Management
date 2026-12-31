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
  | 'settings'
  | 'calendar'
  | 'qr'
  | 'rooms'
  | 'home'
  | 'history'
  | 'logout'
  | 'menu'
  | 'close'
  | 'trend-up'
  | 'map-pin'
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
