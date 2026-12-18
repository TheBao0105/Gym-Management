import { Component, inject, input, output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { GpIconComponent, GpIconName } from '../icon/gp-icon.component';
import { TranslatePipe } from '../../pipes/translate.pipe';

interface NavItem {
  labelKey: string;
  route: string;
  icon: GpIconName;
  adminOnly?: boolean;
}

interface NavGroup {
  titleKey?: string;
  items: NavItem[];
}

@Component({
  selector: 'app-sidebar',
  standalone: true,
  imports: [CommonModule, RouterLink, RouterLinkActive, GpIconComponent, TranslatePipe],
  templateUrl: './sidebar.component.html',
  styleUrl: './sidebar.component.scss'
})
export class SidebarComponent {
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);

  mobileOpen = input<boolean>(false);
  closeMobile = output<void>();

  readonly staffNavGroups: NavGroup[] = [
    {
      titleKey: 'navigation.groupMain',
      items: [
        { labelKey: 'navigation.overview', route: '/admin/dashboard', icon: 'overview' },
        { labelKey: 'navigation.members', route: '/admin/members', icon: 'users' },
        { labelKey: 'navigation.employees', route: '/admin/staff', icon: 'employees', adminOnly: true },
        { labelKey: 'navigation.trainers', route: '/admin/trainers', icon: 'dumbbell' },
        { labelKey: 'navigation.packages', route: '/admin/packages', icon: 'package' },
        { labelKey: 'navigation.memberships', route: '/admin/memberships', icon: 'membership' },
        { labelKey: 'navigation.payments', route: '/admin/payments', icon: 'payments' },
        { labelKey: 'navigation.analytics', route: '/admin/reports', icon: 'analytics', adminOnly: true },
        { labelKey: 'navigation.settings', route: '/admin/accounts', icon: 'settings', adminOnly: true }
      ]
    },
    {
      titleKey: 'navigation.groupOperations',
      items: [
        { labelKey: 'navigation.schedules', route: '/admin/schedule', icon: 'calendar' },
        { labelKey: 'navigation.bookings', route: '/admin/bookings', icon: 'bookings' },
        { labelKey: 'navigation.qrCheckin', route: '/admin/qr-checkin', icon: 'qr' },
        { labelKey: 'navigation.rooms', route: '/admin/rooms', icon: 'rooms' },
        { labelKey: 'navigation.aiCoach', route: '/ai-coach', icon: 'sparkles' }
      ]
    }
  ];

  readonly memberNavItems: NavItem[] = [
    { labelKey: 'navigation.portalHome', route: '/portal/dashboard', icon: 'home' },
    { labelKey: 'navigation.portalPayment', route: '/portal/payment', icon: 'payments' },
    { labelKey: 'navigation.portalBooking', route: '/portal/booking', icon: 'calendar' },
    { labelKey: 'navigation.portalHistory', route: '/portal/history', icon: 'history' },
    { labelKey: 'workoutHistory.title', route: '/portal/workout-history', icon: 'history' },
    { labelKey: 'navigation.portalMyQr', route: '/portal/my-qr', icon: 'qr' },
    { labelKey: 'navigation.aiCoach', route: '/ai-coach', icon: 'sparkles' },
    { labelKey: 'navigation.portalProfile', route: '/portal/profile', icon: 'user' }
  ];

  hasVisibleItems(group: NavGroup): boolean {
    return group.items.some((i) => !i.adminOnly || this.auth.isAdmin());
  }

  userInitials(): string {
    const name = this.auth.currentUser()?.fullName || 'GP';
    const parts = name.trim().split(/\s+/);
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }

  roleLabel(): string {
    const role = this.auth.userRole();
    if (role === 'ADMIN') return this.i18n.t('common.roles.ADMIN');
    if (role === 'EMPLOYEE') return this.i18n.t('common.roles.staffOps');
    return this.i18n.t('common.roles.gymMember');
  }
}
