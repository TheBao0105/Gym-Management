import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { MainLayoutComponent } from './shared/components/layout/main-layout.component';

export const routes: Routes = [
  // Public Auth Routes
  {
    path: 'login',
    loadComponent: () => import('./pages/auth/login.component').then(m => m.LoginComponent)
  },
  {
    path: 'register',
    loadComponent: () => import('./pages/auth/register.component').then(m => m.RegisterComponent)
  },

  // Authenticated App Shell with Sidebar & Header
  {
    path: '',
    component: MainLayoutComponent,
    canActivate: [authGuard],
    children: [
      // Default redirect
      {
        path: '',
        pathMatch: 'full',
        redirectTo: 'admin/dashboard'
      },

      // Admin & Staff Operations
      {
        path: 'admin/dashboard',
        loadComponent: () => import('./pages/admin/dashboard/admin-dashboard.component').then(m => m.AdminDashboardComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/qr-checkin',
        loadComponent: () => import('./pages/admin/qr-checkin/qr-checkin.component').then(m => m.QrCheckinComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/members',
        loadComponent: () => import('./pages/admin/members/member-management.component').then(m => m.MemberManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/bookings',
        loadComponent: () => import('./pages/admin/bookings/booking-management.component').then(m => m.BookingManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/schedule',
        loadComponent: () => import('./pages/admin/schedule/schedule-management.component').then(m => m.ScheduleManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/trainers',
        loadComponent: () => import('./pages/admin/trainers/trainer-management.component').then(m => m.TrainerManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/rooms',
        loadComponent: () => import('./pages/admin/rooms/room-management.component').then(m => m.RoomManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/packages',
        loadComponent: () => import('./pages/admin/packages/package-management.component').then(m => m.PackageManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },
      {
        path: 'admin/payments',
        loadComponent: () => import('./pages/admin/payments/payment-management.component').then(m => m.PaymentManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN', 'STAFF'] }
      },

      // Admin Only
      {
        path: 'admin/accounts',
        loadComponent: () => import('./pages/admin/accounts/account-management.component').then(m => m.AccountManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN'] }
      },
      {
        path: 'admin/staff',
        loadComponent: () => import('./pages/admin/staff/staff-management.component').then(m => m.StaffManagementComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN'] }
      },
      {
        path: 'admin/reports',
        loadComponent: () => import('./pages/admin/reports/report-analytics.component').then(m => m.ReportAnalyticsComponent),
        canActivate: [authGuard],
        data: { roles: ['ADMIN'] }
      },

      // Member Portal
      {
        path: 'portal/dashboard',
        loadComponent: () => import('./pages/member/portal-dashboard/member-portal-dashboard.component').then(m => m.MemberPortalDashboardComponent),
        canActivate: [authGuard],
        data: { roles: ['MEMBER', 'ADMIN'] }
      },
      {
        path: 'portal/my-qr',
        loadComponent: () => import('./pages/member/my-qr/member-my-qr.component').then(m => m.MemberMyQrComponent),
        canActivate: [authGuard],
        data: { roles: ['MEMBER', 'ADMIN'] }
      },
      {
        path: 'portal/booking',
        loadComponent: () => import('./pages/member/booking/member-booking.component').then(m => m.MemberBookingComponent),
        canActivate: [authGuard],
        data: { roles: ['MEMBER', 'ADMIN'] }
      },
      {
        path: 'portal/history',
        loadComponent: () => import('./pages/member/history/member-history.component').then(m => m.MemberHistoryComponent),
        canActivate: [authGuard],
        data: { roles: ['MEMBER', 'ADMIN'] }
      },
      {
        path: 'portal/payment',
        loadComponent: () => import('./pages/member/payment/member-payment.component').then(m => m.MemberPaymentComponent),
        canActivate: [authGuard],
        data: { roles: ['MEMBER', 'ADMIN'] }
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
    redirectTo: 'admin/dashboard'
  }
];
