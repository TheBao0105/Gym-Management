import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Observable, of, throwError } from 'rxjs';
import { I18nService } from './core/services/i18n.service';
import { App } from './app';
import { PaginationComponent } from './shared/components/pagination/pagination.component';
import { ToastService } from './core/services/toast.service';
import { GymApiService, toLocalIsoDateTime } from './core/services/gym-api.service';
import { MemberMyQrComponent } from './pages/member/my-qr/member-my-qr.component';
import { MemberPaymentComponent } from './pages/member/payment/member-payment.component';
import { PaymentManagementComponent } from './pages/admin/payments/payment-management.component';
import { MemberBookingComponent } from './pages/member/booking/member-booking.component';
import { MemberManagementComponent } from './pages/admin/members/member-management.component';
import { StaffManagementComponent } from './pages/admin/staff/staff-management.component';
import { AdminDashboardComponent } from './pages/admin/dashboard/admin-dashboard.component';
import { MembershipManagementComponent } from './pages/admin/memberships/membership-management.component';
import { QrCheckinComponent } from './pages/admin/qr-checkin/qr-checkin.component';
import { SidebarComponent } from './shared/components/sidebar/sidebar.component';
import { AuthService } from './core/services/auth.service';
import { MemberDto, MembershipDto, PaymentDto, ScheduleDto } from './core/models/api.models';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([])]
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('should render router-outlet', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('router-outlet')).toBeTruthy();
  });
});

describe('PaginationComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginationComponent]
    }).compileComponents();
  });

  it('computes start and end item ranges accurately', () => {
    const fixture = TestBed.createComponent(PaginationComponent);
    fixture.componentRef.setInput('page', 1);
    fixture.componentRef.setInput('size', 10);
    fixture.componentRef.setInput('totalElements', 25);
    fixture.componentRef.setInput('totalPages', 3);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent || '';
    expect(text).toContain('11–20');
    expect(text).toContain('25');
  });
});

describe('ToastService', () => {
  it('adds and removes toast notifications', () => {
    const service = new ToastService();
    service.success('Thành công', 'Đã lưu dữ liệu');
    expect(service.toasts().length).toBe(1);
    expect(service.toasts()[0].title).toBe('Thành công');

    const id = service.toasts()[0].id;
    service.remove(id);
    expect(service.toasts().length).toBe(0);
  });
});

describe('ERR-01: MemberMyQrComponent QR image source normalization', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [MemberMyQrComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: GymApiService,
          useValue: {
            getMyQr: () =>
              of({
                memberCode: 'APX-1001',
                qrPayload: 'GYM_QR:token123',
                qrImageBase64: 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUA',
                rotatedAt: null
              }),
            getMyMemberships: () => of({ content: [], page: 0, size: 5, totalElements: 0, totalPages: 0, first: true, last: true }),
            getCheckInHistory: () => of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true })
          }
        }
      ]
    }).compileComponents();
  });

  it('normalizes both pure Base64 and Data URI without duplicating data:image/png;base64 prefix', () => {
    const fixture = TestBed.createComponent(MemberMyQrComponent);
    const comp = fixture.componentInstance;

    const fromDataUri = comp.resolveQrSrc('data:image/png;base64,iVBORw0KGgo=');
    const fromPureBase64 = comp.resolveQrSrc('iVBORw0KGgo=');

    expect(fromDataUri).toBe('data:image/png;base64,iVBORw0KGgo=');
    expect(fromPureBase64).toBe('data:image/png;base64,iVBORw0KGgo=');
    expect(fromDataUri.includes('data:image/png;base64,data:image/')).toBe(false);

    fixture.detectChanges();
    const img = (fixture.nativeElement as HTMLElement).querySelector('img.gp-qr-img') as HTMLImageElement | null;
    expect(img).toBeTruthy();
    expect(img?.getAttribute('src')).toBe('data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUA');
  });
});

describe('ERR-05: VietQR reopen validation in Member & Admin payment screens', () => {
  const samplePayment = (overrides: Partial<PaymentDto> = {}): PaymentDto => ({
    id: 55,
    paymentCode: 'GYM123456789',
    membershipId: 10,
    membershipStatus: 'PENDING',
    packageName: 'VIP Gold',
    memberId: 1,
    memberCode: 'APX-001',
    memberName: 'Nguyễn Văn A',
    amount: 1200000,
    method: 'VIETQR',
    status: 'PENDING',
    transferContent: 'GYM123456789',
    bankAccountNo: '108876543210',
    qrImageUrl: null,
    expiresAt: new Date(Date.now() + 10 * 60 * 1000).toISOString(),
    paidAt: null,
    provider: null,
    providerTransactionId: null,
    receivedAmount: null,
    refundAmount: null,
    refundedAt: null,
    refundReason: null,
    failureReason: null,
    notes: null,
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
    ...overrides
  });

  it('allows reopening QR only for valid PENDING VIETQR and fetches qrImageUrl if missing', async () => {
    let fetchedPaymentId: number | null = null;
    await TestBed.configureTestingModule({
      imports: [MemberPaymentComponent, PaymentManagementComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: GymApiService,
          useValue: {
            getPackages: () => of({ content: [], page: 0, size: 50, totalElements: 0, totalPages: 0, first: true, last: true }),
            getMyMemberships: () => of({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
            getMemberships: () => of({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0, first: true, last: true }),
            getPaymentHistory: () => of({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
            getPaymentById: (id: number) => {
              fetchedPaymentId = id;
              return of(samplePayment({ id, qrImageUrl: 'https://img.vietqr.io/image/test.png' }));
            }
          }
        }
      ]
    }).compileComponents();

    const memberComp = TestBed.createComponent(MemberPaymentComponent).componentInstance;
    const adminComp = TestBed.createComponent(PaymentManagementComponent).componentInstance;

    const validPending = samplePayment();
    const validMbBankPending = samplePayment({
      id: 56,
      method: 'MB_BANK',
      bankCode: 'MBBank',
      bankAccountNo: '000000000123',
      bankAccountName: 'CONG TY GYMPRO',
      qrImageUrl: 'https://vietqr.app/img?acc=000000000123&bank=MBBank&amount=1200000&des=GYM123456789'
    });
    const paidSuccess = samplePayment({ status: 'SUCCESS' });
    const cancelledFailed = samplePayment({ status: 'FAILED' });
    const reviewRequired = samplePayment({ status: 'REVIEW_REQUIRED', failureReason: 'Sai số tiền chuyển khoản' });
    const expiredStatus = samplePayment({ status: 'EXPIRED' });
    const pastExpiryTime = samplePayment({ method: 'MB_BANK', expiresAt: new Date(Date.now() - 60_000).toISOString() });
    const cancelledMembership = samplePayment({ method: 'MB_BANK', membershipStatus: 'CANCELLED' });

    expect(memberComp.canOpenQr(validPending)).toBe(true);
    expect(adminComp.canOpenQr(validPending)).toBe(true);
    expect(memberComp.canOpenQr(validMbBankPending)).toBe(true);
    expect(adminComp.canOpenQr(validMbBankPending)).toBe(true);

    for (const invalid of [paidSuccess, cancelledFailed, reviewRequired, expiredStatus, pastExpiryTime, cancelledMembership]) {
      expect(memberComp.canOpenQr(invalid)).toBe(false);
      expect(adminComp.canOpenQr(invalid)).toBe(false);
    }

    adminComp.viewQrPayment(validPending);
    expect(fetchedPaymentId).toBe(55);
    expect(adminComp.activeQrPayment()?.qrImageUrl).toBe('https://img.vietqr.io/image/test.png');
    memberComp.ngOnDestroy();
  });
});

describe('ERR-13: MemberBookingComponent local Vietnam datetime formatting', () => {
  type ScheduleRequest = { page: number; fromTime: string; toTime: string; keyword?: string };

  function setupBooking(getSchedules: (params: ScheduleRequest) => Observable<{
    page: number; totalPages: number; content: { id: number }[];
  }>) {
    TestBed.configureTestingModule({
      imports: [MemberBookingComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        { provide: GymApiService, useValue: { getSchedules } }
      ]
    });
    return TestBed.createComponent(MemberBookingComponent);
  }

  it('loads all schedule pages in order with the same search window', () => {
    const requests: ScheduleRequest[] = [];
    const component = setupBooking(params => {
      requests.push(params);
      return of({ page: params.page, totalPages: 2, content: [{ id: params.page + 1 }] });
    }).componentInstance;
    component.keyword = '  yoga  ';
    component.loadSchedules();

    expect(requests.map(request => request.page)).toEqual([0, 1]);
    expect(requests[0].keyword).toBe('yoga');
    expect(requests[1]).toEqual({ ...requests[0], page: 1 });
    expect(component.schedules().map(schedule => schedule.id)).toEqual([1, 2]);
    expect(component.loading()).toBe(false);
  });

  it('formats local date-time without UTC shift and preserves 7-day schedule filtering', () => {
    let capturedFromTime = '';
    let capturedToTime = '';
    const fixture = setupBooking(params => {
      capturedFromTime = params.fromTime;
      capturedToTime = params.toTime;
      return of({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0, first: true, last: true });
    });
    const comp = fixture.componentInstance;
    const sampleDate = new Date(2026, 10, 30, 16, 45, 9); // 2026-11-30 16:45:09 local
    expect(toLocalIsoDateTime(sampleDate)).toBe('2026-11-30T16:45:09');
    expect(comp.next7Days().length).toBe(7);

    comp.loadSchedules();
    const now = new Date();
    const expectedPrefix = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}T${String(now.getHours()).padStart(2, '0')}`;
    expect(capturedFromTime.startsWith(expectedPrefix)).toBe(true);
    now.setDate(now.getDate() + 7);
    now.setHours(0, 0, 0, 0);
    expect(capturedToTime).toBe(toLocalIsoDateTime(now));
    const days = comp.next7Days();
    const [first, last, outside] = [days[0].isoDate, days[6].isoDate, capturedToTime.slice(0, 10)]
      .map((date, id) => ({ id, startTime: date + 'T23:30:00' } as ScheduleDto));
    comp.schedules.set([first, last, outside]);
    expect(comp.filteredSchedules()).toEqual([first, last]);
    comp.selectDate(days[6].isoDate);
    expect(comp.filteredSchedules()).toEqual([last]);

    comp.i18n.setLang('en');
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Next 7 days');
    expect(page.textContent).toContain('No classes scheduled');
    comp.error.set(true);
    fixture.detectChanges();
    expect(page.textContent).toContain('Could not load open classes.');
    comp.i18n.setLang('vi');
    fixture.detectChanges();
    expect(page.textContent).toContain('Không thể tải danh sách lớp học.');
    expect(page.textContent).toContain('Hôm nay');
  });
});

describe('ERR-15: Password validation consistency in Member and Staff creation vs update', () => {
  it('requires password >= 6 chars on creation but allows updating without password', async () => {
    let createMemberCalled = false;
    let updateMemberCalled = false;
    let createEmployeeCalled = false;
    let updateEmployeeCalled = false;

    await TestBed.configureTestingModule({
      imports: [MemberManagementComponent, StaffManagementComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: GymApiService,
          useValue: {
            getMembers: () => of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }),
            getPackages: () => of({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0, first: true, last: true }),
            getEmployees: () => of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }),
            createMember: () => {
              createMemberCalled = true;
              return of({});
            },
            updateMember: () => {
              updateMemberCalled = true;
              return of({});
            },
            createEmployee: () => {
              createEmployeeCalled = true;
              return of({});
            },
            updateEmployee: () => {
              updateEmployeeCalled = true;
              return of({});
            }
          }
        }
      ]
    }).compileComponents();

    const memberComp = TestBed.createComponent(MemberManagementComponent).componentInstance;
    memberComp.openCreateModal();
    memberComp.memberForm.fullName = 'Hội viên Mới';
    memberComp.memberForm.email = 'hv@gympro.vn';
    memberComp.memberForm.password = '123'; // < 6 chars
    memberComp.saveMember();
    expect(createMemberCalled).toBe(false);

    memberComp.memberForm.password = '123456'; // valid >= 6 chars
    memberComp.saveMember();
    expect(createMemberCalled).toBe(true);

    // Updating existing member does not require password
    memberComp.editingMember.set({ id: 10, fullName: 'HV Cũ', email: 'hv@gympro.vn' } as any);
    memberComp.memberForm.password = '';
    memberComp.saveMember();
    expect(updateMemberCalled).toBe(true);

    const staffComp = TestBed.createComponent(StaffManagementComponent).componentInstance;
    staffComp.openCreateModal();
    staffComp.form.fullName = 'Nhân viên Mới';
    staffComp.form.email = 'nv@gympro.vn';
    staffComp.form.password = ''; // empty
    staffComp.saveEmployee();
    expect(createEmployeeCalled).toBe(false);

    staffComp.form.password = 'Staff@123';
    staffComp.saveEmployee();
    expect(createEmployeeCalled).toBe(true);

    // Updating existing employee does not require password
    staffComp.editingEmployee.set({ id: 20, fullName: 'NV Cũ', email: 'nv@gympro.vn' } as any);
    staffComp.form.password = '';
    staffComp.saveEmployee();
    expect(updateEmployeeCalled).toBe(true);
  });
});

describe('Blue Ocean SaaS Dashboard & Navigation', () => {
  it('renders 4 overview KPIs, Membership Growth, Top Trainers, Attendance, Today Schedule, and 9 primary nav links', async () => {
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
    const routes = ['dashboard', 'members', 'staff', 'trainers', 'packages', 'memberships', 'payments', 'reports', 'accounts'];
    const labels = {
      vi: ['Tổng quan', 'Hội viên', 'Nhân viên', 'Huấn luyện viên', 'Gói tập', 'Đăng ký gói', 'Thanh toán', 'Báo cáo & Thống kê', 'Tài khoản & Cài đặt'],
      en: ['Overview', 'Members', 'Employees', 'Trainers', 'Packages', 'Memberships', 'Payments', 'Analytics', 'Settings']
    };
    for (const lang of ['vi', 'en'] as const) {
      i18n.setLang(lang);
      sidebarFixture.detectChanges();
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

describe('MembershipManagementComponent status display and cancel button visibility', () => {
  const buildMembership = (overrides: Partial<MembershipDto>): MembershipDto => ({
    id: 1,
    memberId: 10,
    memberCode: 'APX-1001',
    memberName: 'Nguyễn Minh Tâm',
    memberEmail: 'tam@apex.gym',
    packageId: 5,
    packageCode: 'FIT-01M',
    packageName: 'Standard 1M',
    durationDays: 30,
    durationMonths: 1,
    priceAtPurchase: 900000,
    startDate: '2026-12-01',
    endDate: '2026-12-30',
    status: 'ACTIVE',
    renewedFromId: null,
    activatedAt: '2026-12-01T08:00:00',
    cancelledAt: null,
    cancelReason: null,
    notes: null,
    validForUse: true,
    createdAt: '2026-12-01T08:00:00',
    updatedAt: '2026-12-01T08:00:00',
    ...overrides
  });

  it('distinguishes active-in-use, future scheduled renewal, and overdue ACTIVE memberships and hides cancel on overdue', async () => {
    const tempComp = Object.prototype;
    void tempComp;

    let itemsToReturn: MembershipDto[] = [];

    await TestBed.configureTestingModule({
      imports: [MembershipManagementComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: GymApiService,
          useValue: {
            getMemberships: () =>
              of({
                content: itemsToReturn,
                page: 0,
                size: 10,
                totalElements: itemsToReturn.length,
                totalPages: 1,
                first: true,
                last: true
              }),
            getMembers: () => of({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0, first: true, last: true }),
            getPackages: () => of({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0, first: true, last: true })
          }
        }
      ]
    }).compileComponents();

    const probe = TestBed.createComponent(MembershipManagementComponent).componentInstance;
    const today = probe.todayIsoDate();
    const addDays = (iso: string, delta: number): string => {
      const [y, m, d] = iso.split('-').map(Number);
      const dt = new Date(Date.UTC(y, m - 1, d + delta));
      return dt.toISOString().slice(0, 10);
    };

    const currentActive = buildMembership({
      id: 101,
      memberName: 'HV Đang Tập',
      startDate: addDays(today, -5),
      endDate: addDays(today, 24),
      status: 'ACTIVE',
      validForUse: true
    });
    const futureActive = buildMembership({
      id: 102,
      memberName: 'HV Chờ Hiệu Lực',
      startDate: addDays(today, 25),
      endDate: addDays(today, 54),
      status: 'ACTIVE',
      validForUse: false
    });
    const overdueActive = buildMembership({
      id: 103,
      memberName: 'HV Đã Quá Hạn',
      startDate: addDays(today, -35),
      endDate: addDays(today, -1),
      status: 'ACTIVE',
      validForUse: false
    });

    itemsToReturn = [currentActive, futureActive, overdueActive];

    const fixture = TestBed.createComponent(MembershipManagementComponent);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    expect(comp.statusLabel(currentActive, today)).toBe('Đang hiệu lực');
    expect(comp.statusBadgeClass(currentActive, today)).toBe('gp-badge-success');
    expect(comp.canCancel(currentActive, today)).toBe(true);

    expect(comp.statusLabel(futureActive, today)).toBe('Gia hạn (Chờ hiệu lực)');
    expect(comp.statusBadgeClass(futureActive, today)).toBe('gp-badge-info');
    expect(comp.canCancel(futureActive, today)).toBe(true);

    expect(comp.statusLabel(overdueActive, today)).toBe('Hết hạn');
    expect(comp.statusBadgeClass(overdueActive, today)).toBe('gp-badge-neutral');
    expect(comp.canCancel(overdueActive, today)).toBe(false);

    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr'));
    expect(rows.length).toBe(3);

    expect(rows[0].textContent).toContain('Đang hiệu lực');
    expect(rows[0].textContent).toContain('Hủy gói');

    expect(rows[1].textContent).toContain('Gia hạn (Chờ hiệu lực)');
    expect(rows[1].textContent).toContain('Hủy gói');

    expect(rows[2].textContent).toContain('Hết hạn');
    expect(rows[2].textContent).not.toContain('Gia hạn (Chờ hiệu lực)');
    expect(rows[2].textContent).toContain('Gia hạn');
    expect(rows[2].textContent).not.toContain('Hủy gói');
  });
});

describe('Feature 01: MB Bank VietQR Modal details, reopen without duplicate 409, and status sync', () => {
  it('renders MB Bank details, countdown, and syncs PENDING -> SUCCESS / REVIEW_REQUIRED without manual confirm button', async () => {
    let createQrCallCount = 0;
    let polledPayment: PaymentDto = {
      id: 88,
      paymentCode: 'GYMMB999888777',
      membershipId: 20,
      membershipStatus: 'PENDING',
      packageId: 7,
      packageName: 'VIP 3 Tháng',
      memberId: 10,
      memberCode: 'APX-1010',
      memberName: 'Trần Quốc Bảo',
      amount: 2400000,
      method: 'MB_BANK',
      status: 'PENDING',
      transferContent: 'GYMMB999888777',
      bankCode: 'MBBank',
      bankAccountNo: '000000000123',
      bankAccountName: 'CONG TY GYMPRO',
      qrImageUrl: 'https://vietqr.app/img?acc=000000000123&bank=MBBank&amount=2400000&des=GYMMB999888777',
      expiresAt: new Date(Date.now() + 14 * 60 * 1000).toISOString(),
      paidAt: null,
      provider: 'SEPAY',
      providerTransactionId: null,
      bankReferenceCode: null,
      receivedAmount: null,
      refundAmount: null,
      refundedAt: null,
      refundReason: null,
      failureReason: null,
      notes: null,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    };

    const pendingMs: MembershipDto = {
      id: 20,
      memberId: 10,
      memberCode: 'APX-1010',
      memberName: 'Trần Quốc Bảo',
      memberEmail: 'bao@apex.gym',
      packageId: 7,
      packageCode: 'FIT-03M',
      packageName: 'VIP 3 Tháng',
      durationDays: 90,
      durationMonths: 3,
      priceAtPurchase: 2400000,
      startDate: null,
      endDate: null,
      status: 'PENDING',
      renewedFromId: null,
      activatedAt: null,
      cancelledAt: null,
      cancelReason: null,
      notes: null,
      validForUse: false,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    };

    await TestBed.configureTestingModule({
      imports: [MemberPaymentComponent, PaymentManagementComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: AuthService,
          useValue: {
            isAdmin: () => true,
            isMember: () => true,
            userRole: () => 'MEMBER',
            currentUser: () => ({ id: 3, fullName: 'Trần Quốc Bảo', email: 'bao@apex.gym', role: 'MEMBER' })
          }
        },
        {
          provide: GymApiService,
          useValue: {
            getPackages: () => of({ content: [], page: 0, size: 50, totalElements: 0, totalPages: 0, first: true, last: true }),
            getMyMemberships: () => of({ content: [pendingMs], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true }),
            getMemberships: () => of({ content: [pendingMs], page: 0, size: 100, totalElements: 1, totalPages: 1, first: true, last: true }),
            getPaymentHistory: () => of({ content: [polledPayment], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true }),
            createQrPayment: () => {
              createQrCallCount++;
              return of(polledPayment);
            },
            getPaymentById: () => of(polledPayment)
          }
        }
      ]
    }).compileComponents();

    const memberFixture = TestBed.createComponent(MemberPaymentComponent);
    const memberComp = memberFixture.componentInstance;
    memberFixture.detectChanges();

    // Mở lại QR đang PENDING cho cùng Membership không gọi lại API createQrPayment (tránh lỗi 409)
    memberComp.payMembershipQr(pendingMs);
    memberFixture.detectChanges();
    expect(createQrCallCount).toBe(0);
    expect(memberComp.activeQrPayment()?.paymentCode).toBe('GYMMB999888777');

    const modalEl = memberFixture.nativeElement as HTMLElement;
    expect(modalEl.textContent).toContain('MB Bank (BIN 970422)');
    expect(modalEl.textContent).toContain('000000000123');
    expect(modalEl.textContent).toContain('CONG TY GYMPRO');
    expect(modalEl.textContent).toContain('2,400,000');
    expect(modalEl.textContent).toContain('GYMMB999888777');
    expect(modalEl.textContent).not.toContain('Tôi đã thanh toán');

    // Khi backend chuyển sang REVIEW_REQUIRED, modal đồng bộ trạng thái đối soát
    polledPayment = { ...polledPayment, status: 'REVIEW_REQUIRED', failureReason: 'Sai số tiền chuyển khoản' };
    memberComp.checkQrNow();
    memberFixture.detectChanges();
    expect(memberComp.activeQrPayment()?.status).toBe('REVIEW_REQUIRED');
    expect(modalEl.textContent).toContain('Cần đối soát');

    // Màn hình Admin ẩn nút thu tiền trực tiếp tại quầy và hiển thị bộ lọc MB_BANK / REVIEW_REQUIRED
    const adminFixture = TestBed.createComponent(PaymentManagementComponent);
    adminFixture.detectChanges();
    const adminText = (adminFixture.nativeElement as HTMLElement).textContent || '';
    expect(adminText).toContain('MB Bank VietQR');
    expect(adminText).toContain('Cần đối soát');
    expect(adminText).not.toContain('+ Thu tiền tại quầy');

    memberComp.ngOnDestroy();
    adminFixture.componentInstance.ngOnDestroy();
  });
});

describe('Feature 03: QR Check-in Camera Scanner (BarcodeDetector, permission denied, unsupported, cooldown, manual fallback) & MemberMyQr prioritization', () => {
  const originalBarcodeDetector = (globalThis as Record<string, unknown>)['BarcodeDetector'];
  const originalMediaDevices = navigator.mediaDevices;

  afterEach(() => {
    if (originalBarcodeDetector === undefined) {
      delete (globalThis as Record<string, unknown>)['BarcodeDetector'];
    } else {
      (globalThis as Record<string, unknown>)['BarcodeDetector'] = originalBarcodeDetector;
    }
    Object.defineProperty(navigator, 'mediaDevices', {
      value: originalMediaDevices,
      configurable: true,
      writable: true
    });
  });

  it('handles unsupported BarcodeDetector, camera permission denied, camera toggle off -> manual scan fallback, and 4s scan cooldown', async () => {
    const scannedPayloads: Array<{ code: string; method?: string }> = [];

    await TestBed.configureTestingModule({
      imports: [QrCheckinComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: GymApiService,
          useValue: {
            getCheckInHistory: () =>
              of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }),
            scanCheckIn: (body: { code: string; method?: string }) => {
              scannedPayloads.push(body);
              return of({
                id: 500 + scannedPayloads.length,
                memberId: 10,
                memberCode: 'APX-1001',
                memberName: 'Nguyễn Minh Tâm',
                membershipId: 50,
                packageName: 'VIP Gold',
                bookingId: null,
                checkInTime: new Date().toISOString(),
                checkOutTime: null,
                method: (body.method as 'QR' | 'MANUAL') || 'QR',
                status: 'CHECKED_IN',
                allowed: true,
                denialReason: null,
                createdAt: new Date().toISOString()
              });
            }
          }
        }
      ]
    }).compileComponents();

    const fixture = TestBed.createComponent(QrCheckinComponent);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    // 1. Trình duyệt không có BarcodeDetector native vẫn bật được Camera QR bình thường nhờ jsQR
    delete (globalThis as Record<string, unknown>)['BarcodeDetector'];
    Object.defineProperty(navigator, 'mediaDevices', {
      value: {
        getUserMedia: async () => ({ getTracks: () => [] })
      },
      configurable: true,
      writable: true
    });

    await comp.startCamera();
    expect(comp.cameraActive()).toBe(true);
    expect(comp.cameraUnsupportedMessage()).toBeNull();
    comp.stopCamera(false);

    // 2. Camera bị từ chối quyền (NotAllowedError) -> hiển thị thông báo lỗi quyền camera
    class MockBarcodeDetector {
      async detect(): Promise<Array<{ rawValue?: string }>> {
        return [];
      }
    }
    (globalThis as Record<string, unknown>)['BarcodeDetector'] = MockBarcodeDetector;
    Object.defineProperty(navigator, 'mediaDevices', {
      value: {
        getUserMedia: async () => {
          const err = new Error('Permission denied');
          err.name = 'NotAllowedError';
          throw err;
        }
      },
      configurable: true,
      writable: true
    });

    await comp.startCamera();
    expect(comp.cameraActive()).toBe(false);
    expect(comp.cameraError()).toContain('Quyền truy cập Camera đã bị từ chối');

    // 3. Bật camera thành công -> sau đó tắt camera (track.stop()) và chuyển sang nhập mã thủ công
    let trackStopped = false;
    Object.defineProperty(navigator, 'mediaDevices', {
      value: {
        getUserMedia: async () => ({
          getTracks: () => [
            {
              stop: () => {
                trackStopped = true;
              }
            }
          ]
        }),
        enumerateDevices: async () => [
          { kind: 'videoinput', deviceId: 'cam-back', label: 'Back Camera' },
          { kind: 'videoinput', deviceId: 'cam-front', label: 'Front Camera' }
        ]
      },
      configurable: true,
      writable: true
    });

    await comp.startCamera();
    expect(comp.cameraActive()).toBe(true);
    expect(comp.availableCameras().length).toBe(2);

    // Kiểm tra cooldown 4 giây chống gửi liên tục cùng một mã QR
    const t0 = 1_700_000_000_000;
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0)).toBe(true);
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 1500)).toBe(false); // bị chặn trong cửa sổ 4s
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 4500)).toBe(true);  // qua 4s được quét lại
    expect(scannedPayloads.length).toBe(2);

    // Tắt camera -> dừng MediaStreamTrack và dùng nhập mã thủ công dự phòng
    comp.stopCamera(true);
    expect(comp.cameraActive()).toBe(false);
    expect(trackStopped).toBe(true);

    comp.scanCode = 'APX-1001';
    comp.scanMethod = 'MANUAL';
    comp.submitScan();
    expect(scannedPayloads.length).toBe(3);
    expect(scannedPayloads[2]).toEqual({ code: 'APX-1001', method: 'MANUAL' });
    expect(comp.lastResult()?.allowed).toBe(true);

    comp.ngOnDestroy();
  });

  type QrRequest = (memberId: number) => Observable<{ memberId: number; qrPayload: string }>;

  function setupMemberQr(api: { getMemberQr: QrRequest; generateMemberQr: QrRequest }) {
    TestBed.configureTestingModule({
      imports: [MemberManagementComponent],
      providers: [provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api }]
    });
    return TestBed.createComponent(MemberManagementComponent).componentInstance;
  }

  it('closes a failed QR lookup but keeps the current code when regeneration fails', () => {
    const failed = throwError(() => new Error('QR unavailable'));
    const comp = setupMemberQr({
      getMemberQr: id => id === 7 ? of({ memberId: id, qrPayload: 'current' }) : failed,
      generateMemberQr: () => failed
    });
    comp.openQrModal({ id: 7 } as MemberDto);
    comp.regenerateMemberQr();
    expect(comp.qrModalOpen()).toBe(true);
    expect(comp.activeMemberQr()?.qrPayload).toBe('current');
    expect(comp.qrLoading()).toBe(false);

    comp.closeQrModal();
    comp.openQrModal({ id: 8 } as MemberDto);
    expect(comp.qrModalOpen()).toBe(false);
    expect(comp.activeMemberQr()).toBeNull();
    expect(comp.qrLoading()).toBe(false);
  });

  it('opens the current member QR without rotating it or caching it in the members list', () => {
    const calls: string[] = [];
    const comp = setupMemberQr({
      getMemberQr: id => { calls.push('read'); return of({ memberId: id, qrPayload: 'current' }); },
      generateMemberQr: id => { calls.push('rotate'); return of({ memberId: id, qrPayload: 'new' }); }
    });
    const profile = { id: 7 } as MemberDto;
    comp.members.set([profile]);
    comp.openQrModal(profile);
    expect(calls).toEqual(['read']);
    expect(comp.activeMemberQr()?.qrPayload).toBe('current');
    comp.regenerateMemberQr();
    expect(calls).toEqual(['read', 'rotate']);
    expect(comp.members()[0]).not.toHaveProperty('qrPayload');
    comp.closeQrModal();
    expect(comp.activeMemberQr()).toBeNull();
  });

  it('MemberMyQrComponent prioritizes validForUse=true membership over newer future renewal', async () => {
    await TestBed.configureTestingModule({
      imports: [MemberMyQrComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: AuthService,
          useValue: {
            currentUser: () => ({ id: 3, fullName: 'Nguyễn Minh Tâm', email: 'tam@apex.gym', role: 'MEMBER' })
          }
        },
        {
          provide: GymApiService,
          useValue: {
            getMyQr: () =>
              of({
                memberCode: 'APX-1001',
                qrPayload: 'GYM_QR:tok-1001',
                qrImageBase64: 'data:image/png;base64,iVBORw0KGgo=',
                rotatedAt: null
              }),
            getMyMemberships: () =>
              of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }),
            getCheckInHistory: () =>
              of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true })
          }
        }
      ]
    }).compileComponents();

    const fixture = TestBed.createComponent(MemberMyQrComponent);
    const comp = fixture.componentInstance;
    const today = '2026-12-05';

    // Backend trả về theo createdAt DESC: gói gia hạn tháng sau đứng ĐẦU mảng, gói đang dùng đứng thứ 2!
    const futureRenewal: MembershipDto = {
      id: 202,
      memberId: 10,
      memberCode: 'APX-1001',
      memberName: 'Nguyễn Minh Tâm',
      memberEmail: 'tam@apex.gym',
      packageId: 6,
      packageCode: 'VIP-03M',
      packageName: 'VIP Tháng Sau',
      durationDays: 90,
      durationMonths: 3,
      priceAtPurchase: 2400000,
      startDate: '2027-01-01',
      endDate: '2027-03-31',
      status: 'ACTIVE',
      renewedFromId: 201,
      activatedAt: '2026-12-05T09:00:00',
      cancelledAt: null,
      cancelReason: null,
      notes: null,
      validForUse: false,
      createdAt: '2026-12-05T09:00:00',
      updatedAt: '2026-12-05T09:00:00'
    };

    const currentValid: MembershipDto = {
      ...futureRenewal,
      id: 201,
      packageName: 'Standard Đang Tập',
      startDate: '2026-12-01',
      endDate: '2026-12-31',
      renewedFromId: null,
      validForUse: true,
      createdAt: '2026-12-01T08:00:00'
    };

    comp.resolveMembershipDisplay([futureRenewal, currentValid], today);
    expect(comp.activeMembership()?.id).toBe(201);
    expect(comp.activeMembership()?.packageName).toBe('Standard Đang Tập');
    expect(comp.upcomingMembership()?.id).toBe(202);

    // Khi hội viên CHỈ có gói tương lai -> activeMembership là null, upcomingMembership hiển thị rõ gói chưa đến ngày hiệu lực
    comp.resolveMembershipDisplay([futureRenewal], today);
    expect(comp.activeMembership()).toBeNull();
    expect(comp.upcomingMembership()?.packageName).toBe('VIP Tháng Sau');
  });
});
