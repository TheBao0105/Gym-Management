import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { roleGuard } from './core/guards/role.guard';
import { guestGuard } from './core/guards/guest.guard';
import { MainLayoutComponent } from './shared/components/layout/main-layout.component';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    loadComponent: () => import('./pages/public/catalog.component').then(m => m.CatalogComponent)
  },
  {
    path: 'packages',
    loadComponent: () => import('./pages/public/catalog.component').then(m => m.CatalogComponent)
  },

  // Public Auth Routes
  {
    path: 'login',
    canActivate: [guestGuard],
    loadComponent: () => import('./pages/auth/login/login.component').then(m => m.LoginComponent)
  },
  {
    path: 'register',
    canActivate: [guestGuard],
    loadComponent: () => import('./pages/auth/register/register.component').then(m => m.RegisterComponent)
  },

  // Authenticated App Shell with Sidebar & Header
  {
    path: '',
    component: MainLayoutComponent,
    canActivate: [authGuard],
    children: [
      // Admin & Employee Operations
      {
        path: 'admin/pt',
        loadComponent: () => import('./pages/trainer/trainer-portal.component').then(m => m.TrainerPortalComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] }
      },
      {
        path: 'trainer/dashboard',
        loadComponent: () => import('./pages/trainer/trainer-portal.component').then(m => m.TrainerPortalComponent),
        canActivate: [roleGuard],
        data: { roles: ['TRAINER'] }
      },
      {
        path: 'admin/dashboard',
        loadComponent: () => import('./pages/admin/dashboard/admin-dashboard.component').then(m => m.AdminDashboardComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/qr-checkin',
        loadComponent: () => import('./pages/admin/qr-checkin/qr-checkin.component').then(m => m.QrCheckinComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/members',
        loadComponent: () => import('./pages/admin/members/member-management.component').then(m => m.MemberManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/memberships',
        loadComponent: () => import('./pages/admin/memberships/membership-management.component').then(m => m.MembershipManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/bookings',
        loadComponent: () => import('./pages/admin/bookings/booking-management.component').then(m => m.BookingManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/schedule',
        loadComponent: () => import('./pages/admin/schedule/schedule-management.component').then(m => m.ScheduleManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/trainers',
        loadComponent: () => import('./pages/admin/trainers/trainer-management.component').then(m => m.TrainerManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/rooms',
        loadComponent: () => import('./pages/admin/rooms/room-management.component').then(m => m.RoomManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/packages',
        loadComponent: () => import('./pages/admin/packages/package-management.component').then(m => m.PackageManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },
      {
        path: 'admin/payments',
        loadComponent: () => import('./pages/admin/payments/payment-management.component').then(m => m.PaymentManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'EMPLOYEE'] }
      },

      {
        path: 'admin/profile',
        loadComponent: () => import('./pages/admin/accounts/account-management.component').then(m => m.AccountManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['EMPLOYEE'] }
      },

      // Admin Only
      {
        path: 'admin/accounts',
        loadComponent: () => import('./pages/admin/accounts/account-management.component').then(m => m.AccountManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] }
      },
      {
        path: 'admin/staff',
        loadComponent: () => import('./pages/admin/staff/staff-management.component').then(m => m.StaffManagementComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] }
      },
      {
        path: 'admin/reports',
        loadComponent: () => import('./pages/admin/reports/report-analytics.component').then(m => m.ReportAnalyticsComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] }
      },

      // Member Portal
      {
        path: 'portal/dashboard',
        loadComponent: () => import('./pages/member/portal-dashboard/member-portal-dashboard.component').then(m => m.MemberPortalDashboardComponent),
        canActivate: [roleGuard],
        data: { roles: ['MEMBER'] }
      },
      {
        path: 'portal/my-qr',
        loadComponent: () => import('./pages/member/my-qr/member-my-qr.component').then(m => m.MemberMyQrComponent),
        canActivate: [roleGuard],
        data: { roles: ['MEMBER'] }
      },
      {
        path: 'portal/booking',
        loadComponent: () => import('./pages/member/booking/member-booking.component').then(m => m.MemberBookingComponent),
        canActivate: [roleGuard],
        data: { roles: ['MEMBER'] }
      },
      {
        path: 'portal/history',
        loadComponent: () => import('./pages/member/history/member-history.component').then(m => m.MemberHistoryComponent),
        canActivate: [roleGuard],
        data: { roles: ['MEMBER'] }
      },
      {
        path: 'portal/workout-history',
        loadComponent: () => import('./pages/member/workout-history/member-workout-history.component').then(m => m.MemberWorkoutHistoryComponent),
        canActivate: [roleGuard],
        data: { roles: ['MEMBER'] }
      },
      {
        path: 'portal/payment',
        loadComponent: () => import('./pages/member/payment/member-payment.component').then(m => m.MemberPaymentComponent),
        canActivate: [roleGuard],
        data: { roles: ['MEMBER'] }
      },
      {
        path: 'portal/profile',
        loadComponent: () => import('./pages/member/profile/member-profile.component').then(m => m.MemberProfileComponent),
        canActivate: [roleGuard],
        data: { roles: ['MEMBER'] }
      },

      // Common AI Assistant
      {
        path: 'ai-coach',
        loadComponent: () => import('./pages/ai-coach/ai-coach-page.component').then(m => m.AiCoachPageComponent)
      }
    ]
  },

  // Fallback
  {
    path: '**',
    redirectTo: 'login'
  }
];
