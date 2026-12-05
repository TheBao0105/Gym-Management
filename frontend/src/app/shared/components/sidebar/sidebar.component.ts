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
  template: `
    <div
      class="gp-sidebar-backdrop"
      *ngIf="mobileOpen()"
      (click)="closeMobile.emit()"
    ></div>

    <aside
      class="gp-sidebar"
      [class.mobile-open]="mobileOpen()"
    >
      <!-- Brand Logo -->
      <div class="gp-sidebar-brand">
        <a
          [routerLink]="auth.isMember() ? '/portal/dashboard' : '/admin/dashboard'"
          class="gp-brand-link"
          (click)="closeMobile.emit()"
        >
          <span class="gp-brand-icon" aria-hidden="true">
            <app-gp-icon name="dumbbell" [size]="20" [strokeWidth]="2.2"></app-gp-icon>
          </span>
          <span class="gp-brand-text-wrap">
            <span class="gp-brand-name">GymPro</span>
            <span class="gp-staff-sub">
              {{ (auth.isMember() ? 'navigation.brandMember' : 'navigation.brandAdmin') | t }}
            </span>
          </span>
        </a>
        <button
          type="button"
          class="gp-drawer-close"
          (click)="closeMobile.emit()"
          [attr.aria-label]="'navigation.closeMenu' | t"
        >
          <app-gp-icon name="close" [size]="18"></app-gp-icon>
        </button>
      </div>

      <!-- Admin / Employee Navigation -->
      <nav class="gp-nav" *ngIf="!auth.isMember()" [attr.aria-label]="'navigation.adminNavAria' | t">
        <div class="gp-nav-group" *ngFor="let group of staffNavGroups">
          <div class="gp-nav-group-title" *ngIf="group.titleKey && hasVisibleItems(group)">
            {{ group.titleKey | t }}
          </div>
          <ng-container *ngFor="let item of group.items">
            <a
              *ngIf="!item.adminOnly || auth.isAdmin()"
              [routerLink]="item.route"
              routerLinkActive="active"
              class="gp-nav-item"
              (click)="closeMobile.emit()"
            >
              <app-gp-icon [name]="item.icon" [size]="18" class="gp-nav-icon"></app-gp-icon>
              <span>{{ item.labelKey | t }}</span>
            </a>
          </ng-container>
        </div>
      </nav>

      <!-- Member Navigation -->
      <nav class="gp-nav" *ngIf="auth.isMember()" [attr.aria-label]="'navigation.memberNavAria' | t">
        <div class="gp-nav-group">
          <div class="gp-nav-group-title">{{ 'navigation.groupPortal' | t }}</div>
          <a
            *ngFor="let item of memberNavItems"
            [routerLink]="item.route"
            routerLinkActive="active"
            class="gp-nav-item"
            (click)="closeMobile.emit()"
          >
            <app-gp-icon [name]="item.icon" [size]="18" class="gp-nav-icon"></app-gp-icon>
            <span>{{ item.labelKey | t }}</span>
          </a>
        </div>
      </nav>

      <!-- User Footer Card -->
      <div class="gp-sidebar-footer">
        <div class="gp-user-mini">
          <div class="gp-user-avatar">{{ userInitials() }}</div>
          <div class="gp-user-meta">
            <div class="gp-user-name">{{ auth.currentUser()?.fullName || ('common.roles.userFallback' | t) }}</div>
            <div class="gp-user-role">{{ roleLabel() }}</div>
          </div>
        </div>
        <button type="button" class="gp-logout-btn" (click)="auth.logout()" [attr.title]="'navigation.logout' | t">
          <app-gp-icon name="logout" [size]="15"></app-gp-icon>
          <span>{{ 'navigation.logout' | t }}</span>
        </button>
      </div>
    </aside>
  `,
  styles: [`
    .gp-sidebar-backdrop {
      display: none;
    }

    .gp-sidebar {
      width: 256px;
      flex-shrink: 0;
      height: 100vh;
      position: sticky;
      top: 0;
      display: flex;
      flex-direction: column;
      background: var(--gp-primary-dark);
      color: #c8daf2;
      border-right: 1px solid rgba(255, 255, 255, 0.06);
      z-index: 40;
      user-select: none;
    }

    .gp-sidebar-brand {
      display: flex;
      align-items: center;
      justify-content: space-between;
      height: 72px;
      padding: 0 20px;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);
    }

    .gp-brand-link {
      display: flex;
      align-items: center;
      gap: 12px;
      text-decoration: none;
      color: inherit;
    }

    .gp-brand-icon {
      width: 38px;
      height: 38px;
      border-radius: 11px;
      background: var(--gp-primary);
      color: #ffffff;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
      box-shadow: 0 4px 12px rgba(22, 133, 232, 0.35);
    }

    .gp-brand-text-wrap {
      display: flex;
      flex-direction: column;
      gap: 2px;
    }

    .gp-brand-name {
      font-size: 17px;
      font-weight: 700;
      letter-spacing: -0.02em;
      color: #ffffff;
      line-height: 1.15;
    }

    .gp-staff-sub {
      font-size: 11.5px;
      color: #82a3cc;
      font-weight: 500;
    }

    .gp-drawer-close {
      display: none;
      background: rgba(255, 255, 255, 0.06);
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 8px;
      color: #c8daf2;
      width: 32px;
      height: 32px;
      align-items: center;
      justify-content: center;
      cursor: pointer;
    }

    .gp-nav {
      flex: 1;
      overflow-y: auto;
      padding: 16px 14px;
      display: flex;
      flex-direction: column;
      gap: 18px;
    }

    .gp-nav::-webkit-scrollbar {
      width: 5px;
    }
    .gp-nav::-webkit-scrollbar-thumb {
      background: rgba(255, 255, 255, 0.14);
      border-radius: 4px;
    }

    .gp-nav-group {
      display: flex;
      flex-direction: column;
      gap: 3px;
    }

    .gp-nav-group-title {
      font-size: 10.5px;
      font-weight: 700;
      letter-spacing: 0.08em;
      color: #6d8fb8;
      padding: 2px 12px 6px;
      text-transform: uppercase;
    }

    .gp-nav-item {
      display: flex;
      align-items: center;
      gap: 11px;
      height: 40px;
      padding: 0 12px;
      border-radius: 10px;
      font-size: 13.5px;
      font-weight: 500;
      color: #bfd3ee;
      text-decoration: none;
      transition: background var(--gp-transition), color var(--gp-transition);
    }

    .gp-nav-item:hover {
      background: rgba(255, 255, 255, 0.07);
      color: #ffffff;
    }

    .gp-nav-item.active {
      background: var(--gp-primary);
      color: #ffffff;
      font-weight: 600;
      box-shadow: 0 4px 14px rgba(22, 133, 232, 0.32);
    }

    .gp-nav-icon {
      opacity: 0.88;
      transition: opacity var(--gp-transition);
    }

    .gp-nav-item:hover .gp-nav-icon,
    .gp-nav-item.active .gp-nav-icon {
      opacity: 1;
    }

    .gp-sidebar-footer {
      padding: 14px 16px 16px;
      border-top: 1px solid rgba(255, 255, 255, 0.08);
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .gp-user-mini {
      display: flex;
      align-items: center;
      gap: 10px;
    }

    .gp-user-avatar {
      width: 36px;
      height: 36px;
      border-radius: 50%;
      background: rgba(85, 182, 245, 0.2);
      border: 1px solid rgba(85, 182, 245, 0.38);
      color: #ffffff;
      font-size: 12px;
      font-weight: 700;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }

    .gp-user-meta {
      min-width: 0;
      flex: 1;
    }

    .gp-user-name {
      font-size: 13px;
      font-weight: 600;
      color: #ffffff;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .gp-user-role {
      font-size: 11.5px;
      color: #82a3cc;
    }

    .gp-logout-btn {
      width: 100%;
      height: 36px;
      padding: 0 12px;
      border-radius: 9px;
      font-size: 12.5px;
      font-weight: 500;
      cursor: pointer;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: 7px;
      border: 1px solid rgba(255, 255, 255, 0.12);
      background: rgba(255, 255, 255, 0.04);
      color: #d6e4f7;
      transition: all var(--gp-transition);
    }

    .gp-logout-btn:hover {
      background: rgba(255, 255, 255, 0.11);
      border-color: rgba(255, 255, 255, 0.22);
      color: #ffffff;
    }

    @media (max-width: 1024px) {
      .gp-sidebar-backdrop {
        display: block;
        position: fixed;
        inset: 0;
        background: rgba(11, 40, 82, 0.48);
        backdrop-filter: blur(2px);
        z-index: 45;
      }

      .gp-sidebar {
        position: fixed;
        left: 0;
        top: 0;
        bottom: 0;
        z-index: 50;
        transform: translateX(-100%);
        transition: transform 0.22s cubic-bezier(0.4, 0, 0.2, 1);
      }

      .gp-sidebar.mobile-open {
        transform: translateX(0);
      }

      .gp-drawer-close {
        display: inline-flex;
      }
    }
  `]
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
