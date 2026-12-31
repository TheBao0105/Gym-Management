import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter, Router } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { of } from 'rxjs';
import { I18nService } from '../../../core/services/ui/i18n.service';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { AdminDashboardComponent } from './admin-dashboard.component';
import { MainLayoutComponent } from '../../../shared/components/layout/main-layout.component';
import { SidebarComponent } from '../../../shared/components/sidebar/sidebar.component';
import { AuthService } from '../../../core/services/auth.service';

describe('Dashboard and navigation', () => {
  it('keeps section tabs, mobile links and profile access in sync with the signed-in role', async () => {
    const role = signal('ADMIN');
    TestBed.configureTestingModule({ providers: [
      provideRouter([{ path: '**', children: [] }]), provideHttpClient(),
      { provide: AuthService, useValue: {
        userRole: role, isAdmin: () => role() === 'ADMIN', isMember: () => role() === 'MEMBER',
        currentUser: () => ({ fullName: 'GymPro', role: role() })
      } },
      { provide: GymApiService, useValue: { inbox: () => of([]) } }
    ] });
    const fixture = TestBed.createComponent(MainLayoutComponent);
    const root = fixture.nativeElement as HTMLElement;
    const links = (selector: string) => Array.from(root.querySelectorAll(selector), el => el.getAttribute('href'));
    const router = TestBed.inject(Router);
    const visit = async (url: string) => {
      await router.navigateByUrl(url);
      fixture.detectChanges();
    };
    await visit('/admin/pt?trainerId=5');
    expect(links('.section-tabs a')).toEqual(['/admin/staff', '/admin/trainers', '/admin/pt']);
    expect(links('.section-tabs a.active')).toEqual(['/admin/pt']);
    expect(links('.gp-nav-item.active')).toEqual(['/admin/staff']);
    await visit('/admin/accounts');
    expect(links('.section-tabs a')).toEqual(['/admin/reports', '/admin/rooms', '/admin/accounts']);
    role.set('EMPLOYEE');
    await visit('/admin/trainers');
    expect(links('.gp-nav-item')).toEqual(['/admin/dashboard', '/admin/members', '/admin/packages', '/admin/schedule',
      '/admin/qr-checkin', '/admin/payments', '/admin/trainers', '/admin/rooms']);
    expect(links('.section-tabs a')).toEqual([]);
    expect(links('.gp-header-user')).toEqual(['/admin/profile']);
    await visit('/admin/memberships');
    expect(links('.section-tabs a')).toEqual(['/admin/members', '/admin/memberships']);
    await visit('/admin/bookings');
    expect(links('.section-tabs a')).toEqual(['/admin/schedule', '/admin/bookings']);
    role.set('MEMBER');
    await visit('/portal/workout-history');
    expect(links('.gp-nav-item')).toEqual(['/portal/dashboard', '/portal/booking', '/portal/my-qr', '/portal/history', '/portal/payment']);
    expect(links('.gp-mb-link')).toEqual(links('.gp-nav-item'));
    expect(links('.gp-mb-link.active')).toEqual(['/portal/history']);
    expect(links('.section-tabs a')).toEqual(['/portal/history', '/portal/workout-history']);
    expect(links('.gp-header-user')).toEqual(['/portal/profile']);
    role.set('TRAINER');
    await visit('/trainer/dashboard');
    expect(links('.gp-nav-item')).toEqual(['/trainer/dashboard']);
    expect(links('.section-tabs a, .gp-mb-link')).toEqual([]);
  });

  it('renders 4 overview KPIs, Membership Growth, Top Trainers, Attendance, Today Schedule, and 8 primary nav links', async () => {
    await TestBed.configureTestingModule({
      imports: [AdminDashboardComponent, SidebarComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: AuthService,
          useValue: {
            isAdmin: () => true,
            isMember: () => false,
            userRole: () => 'ADMIN',
            currentUser: () => ({ id: 1, fullName: 'Administrator', email: 'admin@apex.gym', role: 'ADMIN' }),
            logout: () => {}
          }
        },
        {
          provide: GymApiService,
          useValue: {
            getDashboardStats: () =>
              of({
                role: 'ADMIN',
                membershipGrowth: [{ month: new Date().toLocaleDateString('sv-SE').slice(0, 7), count: 101 }],
                topTrainers: [{ id: 1, fullName: 'Hoàng Tuấn Anh', specialties: 'Strength', experienceYears: 5,
                  classCount: 31, bookedTotal: 155, capacity: 310 }],
                admin: {
                  totalMembers: 120,
                  activeMembers: 98,
                  activeMemberships: 84,
                  expiredMemberships: 14,
                  totalRevenue: 145000000,
                  monthlyRevenue: 28500000,
              monthlyReceived: 28000000,
                  totalCheckIns: 640,
                  todayCheckIns: 32,
                  totalSchedules: 18,
                  upcomingSchedules: 6,
                  roomUtilizationRate: 76.5
                },
                employee: null,
                member: null
              }),
            getMemberStats: () =>
              of({
                totalMembers: 120,
                activeMembers: 98,
                inactiveMembers: 18,
                suspendedMembers: 4,
                activeMemberships: 84,
                expiredMemberships: 14,
                pendingMemberships: 3,
                newMembersThisMonth: 15
              }),
            getCheckInStats: () =>
              of({
                totalSuccessfulCheckIns: 640,
                todaySuccessfulCheckIns: 32,
                currentlyCheckedIn: 9,
                deniedToday: 1,
                dailyBreakdown: []
              }),
            getSchedules: () =>
              of({
                content: [
                  {
                    id: 10,
                    title: 'Morning HIIT Burn',
                    category: 'CARDIO',
                    roomName: 'Studio A',
                    trainerId: 1,
                    trainerName: 'Hoàng Tuấn Anh',
                    startTime: new Date().toISOString(),
                    endTime: new Date().toISOString(),
                    capacity: 20,
                    bookedCount: 15,
                    status: 'SCHEDULED'
                  }
                ]
              })
          }
        }
      ]
    }).compileComponents();

    const i18n = TestBed.inject(I18nService);
    const sidebarFixture = TestBed.createComponent(SidebarComponent);
    const routes = ['dashboard', 'members', 'packages', 'schedule', 'qr-checkin', 'payments', 'staff', 'reports'];
    const labels = {
      vi: ['Tổng quan', 'Hội viên', 'Gói tập', 'Lịch tập', 'QR Check-in', 'Thanh toán', 'Nhân sự', 'Quản trị'],
      en: ['Overview', 'Members', 'Packages', 'Schedule', 'QR Check-in', 'Payments', 'Team', 'Administration']
    };
    for (const lang of ['vi', 'en'] as const) {
      i18n.setLang(lang);
      sidebarFixture.detectChanges();
      expect(sidebarFixture.nativeElement.querySelectorAll('nav a')).toHaveLength(8);
      routes.forEach((route, index) => {
        const link = sidebarFixture.nativeElement.querySelector('nav a[href="/admin/' + route + '"]');
        expect(link?.textContent.trim()).toBe(labels[lang][index]);
      });
    }

    const dashFixture = TestBed.createComponent(AdminDashboardComponent);
    dashFixture.detectChanges();
    const dashEl = dashFixture.nativeElement as HTMLElement;
    expect(dashEl.querySelectorAll('.gp-stat-card').length).toBe(4);
    expect(dashEl.textContent).toContain('Membership Growth');
    expect(dashEl.textContent).toContain('Top Trainers');
    expect(dashEl.textContent).toContain('Class & Member Attendance');
    expect(dashEl.textContent).toContain("Today's Schedule");
    expect(dashEl.textContent).toContain('Hoàng Tuấn Anh');
    expect(dashEl.textContent).toContain('Morning HIIT Burn');
    expect(dashFixture.componentInstance.totalGrowthCount()).toBe(101);
    expect(dashFixture.componentInstance.topTrainers()[0].utilizationPct).toBe(50);
    i18n.setLang('vi');
  });
});
