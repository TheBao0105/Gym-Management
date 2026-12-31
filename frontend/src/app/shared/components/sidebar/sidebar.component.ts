import { Component, computed, inject, input, output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { GpIconComponent, GpIconName } from '../icon/gp-icon.component';
import { TranslatePipe } from '../../pipes/translate.pipe';

interface NavLink {
  labelKey: string;
  route: string;
}

interface NavItem extends NavLink {
  icon: GpIconName;
  mobileLabelKey?: string;
  tabs?: NavLink[];
}

function section(labelKey: string, icon: GpIconName, tabs: NavLink[]): NavItem {
  return { labelKey, icon, route: tabs[0].route, tabs };
}

@Component({
  selector: 'app-sidebar',
  standalone: true,
  imports: [CommonModule, RouterLink, GpIconComponent, TranslatePipe],
  templateUrl: './sidebar.component.html',
  styleUrl: './sidebar.component.scss'
})
export class SidebarComponent {
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);

  mobileOpen = input<boolean>(false);
  closeMobile = output<void>();

  private readonly router = inject(Router);
  readonly items = computed<NavItem[]>(() => {
    const role = this.auth.userRole();
    if (role === 'TRAINER') {
      return [{ labelKey: 'navigation.teaching', route: '/trainer/dashboard', icon: 'calendar' }];
    }
    if (role === 'MEMBER') {
      return [
        { labelKey: 'navigation.portalHome', route: '/portal/dashboard', icon: 'home' },
        { labelKey: 'navigation.portalBooking', route: '/portal/booking', icon: 'calendar', mobileLabelKey: 'navigation.mobileBooking' },
        { labelKey: 'navigation.portalMyQr', route: '/portal/my-qr', icon: 'qr', mobileLabelKey: 'navigation.mobileQr' },
        section('navigation.mySchedule', 'history', [
          { labelKey: 'navigation.bookedSessions', route: '/portal/history' },
          { labelKey: 'navigation.checkinHistory', route: '/portal/workout-history' }
        ]),
        { labelKey: 'navigation.mobilePackage', route: '/portal/payment', icon: 'payments' }
      ];
    }
    if (role !== 'ADMIN' && role !== 'EMPLOYEE') return [];

    const trainers: NavItem = { labelKey: 'navigation.trainers', route: '/admin/trainers', icon: 'dumbbell' };
    const rooms: NavItem = { labelKey: 'navigation.rooms', route: '/admin/rooms', icon: 'rooms' };
    return [
      { labelKey: 'navigation.overview', route: '/admin/dashboard', icon: 'overview' },
      section('navigation.members', 'users', [
        { labelKey: 'navigation.memberList', route: '/admin/members' },
        { labelKey: 'navigation.memberships', route: '/admin/memberships' }
      ]),
      { labelKey: 'navigation.packages', route: '/admin/packages', icon: 'package' },
      section('navigation.calendar', 'calendar', [
        { labelKey: 'navigation.schedules', route: '/admin/schedule' },
        { labelKey: 'navigation.bookings', route: '/admin/bookings' }
      ]),
      { labelKey: 'navigation.qrCheckin', route: '/admin/qr-checkin', icon: 'qr' },
      { labelKey: 'navigation.payments', route: '/admin/payments', icon: 'payments' },
      role === 'ADMIN' ? section('navigation.people', 'employees', [
        { labelKey: 'navigation.employees', route: '/admin/staff' },
        trainers,
        { labelKey: 'navigation.payroll', route: '/admin/pt' }
      ]) : trainers,
      role === 'ADMIN' ? section('navigation.administration', 'settings', [
        { labelKey: 'navigation.analytics', route: '/admin/reports' },
        rooms,
        { labelKey: 'navigation.settings', route: '/admin/accounts' }
      ]) : rooms
    ];
  });

  readonly activeItem = computed(() => {
    const url = this.router.lastSuccessfulNavigation()?.finalUrl?.toString() ?? this.router.url;
    const path = url.split(/[?#]/, 1)[0];
    return this.items().find(item => item.route === path || item.tabs?.some(tab => tab.route === path));
  });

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
    if (role === 'TRAINER') return this.i18n.t('common.roles.TRAINER');
    return this.i18n.t('common.roles.gymMember');
  }
}
