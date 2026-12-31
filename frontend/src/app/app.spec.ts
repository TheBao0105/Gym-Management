import { CatalogComponent } from './pages/public/catalog.component';
import { RegisterComponent } from './pages/auth/register.component';
import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { StorageService } from './core/services/storage.service';
import { LoginComponent } from './pages/auth/login.component';
import { ReportAnalyticsComponent } from './pages/admin/reports/report-analytics.component';
import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { ActivatedRoute, ActivatedRouteSnapshot, convertToParamMap, provideRouter, Router, RouterStateSnapshot } from '@angular/router';
import { routes } from './app.routes';
import { roleGuard } from './core/guards/role.guard';
import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApiService } from './core/services/api.service';
import { Observable, Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { I18nService } from './core/services/i18n.service';
import { App } from './app';
import { environment } from '../environments/environment';
import { PaginationComponent } from './shared/components/pagination/pagination.component';
import { ToastService } from './core/services/toast.service';
import { GymApiService, toLocalIsoDateTime } from './core/services/gym-api.service';
import { MemberProfileComponent } from './pages/member/profile/member-profile.component';
import { MemberMyQrComponent } from './pages/member/my-qr/member-my-qr.component';
import { AccountManagementComponent } from './pages/admin/accounts/account-management.component';
import { MemberPortalDashboardComponent } from './pages/member/portal-dashboard/member-portal-dashboard.component';
import { MemberPaymentComponent } from './pages/member/payment/member-payment.component';
import { PackageManagementComponent } from './pages/admin/packages/package-management.component';
import { PaymentManagementComponent } from './pages/admin/payments/payment-management.component';
import { MemberBookingComponent } from './pages/member/booking/member-booking.component';
import { ScheduleManagementComponent } from './pages/admin/schedule/schedule-management.component';
import { BookingManagementComponent } from './pages/admin/bookings/booking-management.component';
import { TrainerPortalComponent } from './pages/trainer/trainer-portal.component';
import { MemberHistoryComponent } from './pages/member/history/member-history.component';
import { MemberManagementComponent } from './pages/admin/members/member-management.component';
import { StaffManagementComponent } from './pages/admin/staff/staff-management.component';
import { AdminDashboardComponent } from './pages/admin/dashboard/admin-dashboard.component';
import { MembershipManagementComponent } from './pages/admin/memberships/membership-management.component';
import { QrCheckinComponent } from './pages/admin/qr-checkin/qr-checkin.component';
import { MainLayoutComponent } from './shared/components/layout/main-layout.component';
import { SidebarComponent } from './shared/components/sidebar/sidebar.component';
import { AuthService, authTarget } from './core/services/auth.service';
import { MemberDto, MembershipDto, PackageDto, PaymentDto, ScheduleDto } from './core/models/api.models';

const getSepayStatus = () => of({ enabled: true, mode: 'LIVE', reconciliationEnabled: true });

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
    expect(environment.apiUrl).toBe('http://localhost:8081/api');
  });
});

describe('Public plans and member access', () => {
  it('keeps the selected package through both auth forms and waits for purchase confirmation', async () => {
    const plan = { id: 42, name: 'Gym 30', category: 'SELF', price: 500000, benefits: [], durationDays: 30 };
    const auth = { currentUser: () => null, isLoggedIn: () => false, isMember: () => false,
      login: vi.fn(() => of({ fullName: 'An' })), register: vi.fn(() => of({ fullName: 'An' })) };
    const api = { getPublicPackages: () => of([plan]), getPackages: () => of({ content: [plan, { ...plan, id: 43 }] }),
      getMyMemberships: () => of({ content: [] }), getSepayStatus, getPaymentHistory: () => of({ content: [] }), createMembership: vi.fn() };
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(), provideRouter([
        ...routes.filter(r => ['packages', 'register', 'login'].includes(r.path ?? '')),
        { path: 'portal/payment', component: MemberPaymentComponent }
      ]),
      { provide: AuthService, useValue: auth }, { provide: GymApiService, useValue: api }
    ] });
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/packages', CatalogComponent);
    const href = (selector: string) => harness.routeNativeElement!.querySelector<HTMLAnchorElement>(selector)!.getAttribute('href')!;
    expect(href('article a')).toBe('/register?packageId=42');
    const register = await harness.navigateByUrl(href('article a'), RegisterComponent);
    Object.assign(register, { fullName: 'An Test', email: 'an@example.test', phone: '0900000000', password: 'example' });
    register.onSubmit();
    expect(auth.register).toHaveBeenCalledWith(expect.objectContaining({ fullName: 'An Test' }), { packageId: '42' });
    expect(href('a[href^="/login"]')).toBe('/login?packageId=42');
    await harness.navigateByUrl(href('a[href^="/login"]'), LoginComponent);
    expect(href('a[href^="/register"]')).toBe('/register?packageId=42');
    const form = harness.routeNativeElement!.querySelector('form')!;
    form.querySelector<HTMLInputElement>('#loginEmail')!.value = 'an@example.test';
    form.querySelector<HTMLInputElement>('#loginPassword')!.value = 'example';
    form.requestSubmit();
    expect(auth.login).toHaveBeenCalledWith('an@example.test', 'example', { packageId: '42' });
    const payment = await harness.navigateByUrl('/portal/payment?packageId=42', MemberPaymentComponent);
    expect(payment.visiblePackages()).toEqual([plan]);
    expect(api.createMembership).not.toHaveBeenCalled();
  });

  it('only redirects a member to checkout for a positive package ID', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(),
      { provide: StorageService, useValue: { getItem: () => null, getJson: () => null, removeItem: vi.fn() } }
    ] });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const auth = TestBed.inject(AuthService);
    const selected = authTarget(convertToParamMap({ packageId: '42' }));
    auth.redirectByRole('MEMBER', selected);
    expect(navigate).toHaveBeenLastCalledWith(['/portal/payment'], { queryParams: { packageId: '42' } });
    for (const id of [null, '-1', '0', '1e5', '/admin/dashboard', '9007199254740992']) {
      auth.redirectByRole('MEMBER', authTarget(convertToParamMap({ packageId: id, next: '/admin/dashboard' })));
      expect(navigate).toHaveBeenLastCalledWith(['/portal/dashboard']);
    }
    auth.redirectByRole('ADMIN', selected);
    expect(navigate).toHaveBeenLastCalledWith(['/admin/dashboard']);
    auth.redirectByRole('TRAINER', selected);
    expect(navigate).toHaveBeenLastCalledWith(['/trainer/dashboard']);
    auth.redirectByRole('MEMBER', authTarget(convertToParamMap({ next: 'ai-coach' })));
    expect(navigate).toHaveBeenLastCalledWith(['/ai-coach']);
  });

  it('keeps only the account fields used by the signed-in interface', () => {
    const storage = { getItem: () => null, getJson: () => null, removeItem: vi.fn(), setJson: vi.fn() };
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: StorageService, useValue: storage }
    ] });
    const auth = TestBed.inject(AuthService);
    const http = TestBed.inject(HttpTestingController);
    auth.fetchMe().subscribe();
    http.expectOne(environment.apiUrl + '/auth/me').flush({ data: {
      id: 7, email: 'an@example.test', fullName: 'An', phone: null, role: 'MEMBER', memberId: 42,
      avatarUrl: '/member.png', status: 'ACTIVE', createdAt: '2026-01-01'
    } });
    const user = { id: '7', email: 'an@example.test', fullName: 'An', phone: '', role: 'MEMBER' };
    expect(auth.currentUser()).toStrictEqual(user);
    expect(storage.setJson).toHaveBeenCalledWith('apex_auth_user', user);
    http.verify();
  });

  it('loads the public catalogue without an account and handles errors, retry and empty results', () => {
    TestBed.configureTestingModule({ imports: [CatalogComponent], providers: [
      provideRouter([]), provideHttpClient(), provideHttpClientTesting()
    ] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CatalogComponent);
    const request = () => http.expectOne(environment.apiUrl + '/public/packages?page=0');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.gp-spinner')).toBeTruthy();
    request().flush({}, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    fixture.nativeElement.querySelector('[role=alert] button').click();
    request().flush({ data: { content: [], page: 0, totalPages: 1 } });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('chưa có gói mở bán');
    http.verify();
  });

  it('keeps history available and requests no QR for missing, pending, expired or frozen passes', () => {
    const api = { getMyQr: vi.fn(), getMyMemberships: vi.fn(), getCheckInHistory: () => of({ content: [] }) };
    TestBed.configureTestingModule({ imports: [MemberMyQrComponent], providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api }
    ] });
    for (const pass of [null, { status: 'PENDING' }, { status: 'EXPIRED' }, { status: 'ACTIVE', frozenUntil: '2099-12-01' }]) {
      api.getMyMemberships.mockReturnValue(of({ content: pass ? [pass] : [] }));
      const fixture = TestBed.createComponent(MemberMyQrComponent);
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.gp-qr-img, .gp-qr-actions')).toBeNull();
      expect(fixture.nativeElement.querySelector('a[href="/portal/workout-history"]')).toBeTruthy();
      expect(fixture.nativeElement.querySelector('a[href="/portal/payment"]')).toBeTruthy();
      fixture.destroy();
    }
    expect(api.getMyQr).not.toHaveBeenCalled();
  });

  it('shows payment review, expired and frozen states and only offers QR for a usable pass', () => {
    const api = { getDashboardStats: vi.fn() };
    TestBed.configureTestingModule({ imports: [MemberPortalDashboardComponent], providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(MemberPortalDashboardComponent);
    const draw = (state: object) => {
      api.getDashboardStats.mockReturnValue(of({ member: {
        memberStatus: 'ACTIVE', recentPayments: [], upcomingBookings: [], ...state
      } }));
      fixture.componentInstance.loadData();
      fixture.detectChanges();
      return fixture.nativeElement as HTMLElement;
    };
    const pendingMembership = { id: 4 };
    expect(draw({ pendingMembership }).textContent).toContain('Tiếp tục thanh toán');
    const review = draw({ pendingMembership, paymentNeedsReview: true });
    expect(review.textContent).toContain('không chuyển thêm tiền');
    expect(review.textContent).not.toContain('Tiếp tục thanh toán');
    expect(draw({ hasExpiredPass: true }).textContent).toContain('Đăng ký lại');
    const frozen = draw({ activeMembership: { frozenUntil: '2099-12-01', validForUse: false } });
    expect(frozen.querySelector('a[href="/portal/my-qr"]')).toBeNull();
    expect(frozen.querySelector('a[href="/ai-coach"]')).toBeTruthy();
    const active = draw({ activeMembership: { validForUse: true } });
    expect(active.querySelector('a[href="/portal/my-qr"]')).toBeTruthy();
    expect(active.querySelector('a[href="/portal/booking"]')).toBeNull();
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
            getMyMemberships: () => of({ content: [{ status: 'ACTIVE', validForUse: true }], page: 0, totalPages: 1 }),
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
    expect(fixture.nativeElement.textContent).not.toContain('GYM_QR:token123');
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
    failureReason: null,
    notes: null,
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
    ...overrides
  });

  it('shows simulation instructions, hides stored QR and never confirms locally in TEST', () => {
    const pending = samplePayment({ method: 'MB_BANK', provider: 'SEPAY', qrImageUrl: 'data:image/png;base64,AA==' });
    const api = {
      getSepayStatus: () => of({ enabled: true, mode: 'TEST', reconciliationEnabled: false }),
      getPaymentHistory: () => of({ content: [pending] }),
      getPaymentById: vi.fn(() => of(pending)),
      getMyMemberships: () => of({ content: [] }), getPackages: () => of({ content: [] })
    };
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent, MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    for (const fixture of [TestBed.createComponent(PaymentManagementComponent), TestBed.createComponent(MemberPaymentComponent)]) {
      fixture.detectChanges();
      const page = fixture.componentInstance;
      if (page instanceof PaymentManagementComponent) {
        expect(page.canReconcile(pending)).toBe(false);
        page.viewQrPayment(pending);
      } else page.openQrModal(pending);
      fixture.detectChanges();
      const dialog = fixture.nativeElement.querySelector('.gp-modal-body');
      expect(dialog.textContent).toContain('Không chuyển tiền thật');
      expect(dialog.textContent).toContain(pending.paymentCode);
      expect(dialog.textContent).not.toContain(pending.bankAccountNo);
      expect(dialog.querySelector('img')).toBeNull();
      expect(page.activeQrPayment()?.status).toBe('PENDING');
      fixture.destroy();
    }
  });

  it('leaves payment history readable while SePay is disabled', () => {
    const pending = samplePayment({ method: 'MB_BANK', provider: 'SEPAY' });
    const api = {
      getSepayStatus: () => of({ enabled: false, mode: 'TEST', reconciliationEnabled: false }),
      getPaymentHistory: () => of({ content: [pending] }),
      createQrPayment: vi.fn()
    };
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(PaymentManagementComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Thanh toán SePay đang tắt');
    expect(fixture.nativeElement.textContent).toContain(pending.paymentCode);
    fixture.componentInstance.openQrCreateModal();
    expect(fixture.componentInstance.qrCreateModalOpen()).toBe(false);
    expect(api.createQrPayment).not.toHaveBeenCalled();
  });

  it('reopens the pending payment even when a different member is shown in the filtered list', () => {
    const pending = samplePayment({ method: 'MB_BANK' });
    const api = {
      getSepayStatus, getPaymentHistory: vi.fn(() => of({ content: [pending] })),
      getPaymentById: vi.fn(() => of(pending)),
      createQrPayment: vi.fn(() => of(samplePayment({ id: 99 })))
    };
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const comp = TestBed.createComponent(PaymentManagementComponent).componentInstance;
    comp.keyword = 'phan gia bao';
    comp.payments.set([samplePayment({ id: 13, membershipId: 13, memberId: 13 })]);
    comp.formMembershipId = pending.membershipId;
    comp.submitQrCreate();
    expect(api.createQrPayment).not.toHaveBeenCalled();
    expect(api.getPaymentHistory).toHaveBeenCalledWith(expect.objectContaining({
      membershipId: pending.membershipId, status: 'PENDING'
    }));
    expect(comp.activeQrPayment()?.id).toBe(pending.id);
    expect(comp.keyword).toBe('phan gia bao');
  });

  it('creates only one payment when the order has no open payment and the user submits twice', () => {
    const history = new Subject<{ content: PaymentDto[] }>();
    const api = {
      getSepayStatus, getPaymentHistory: vi.fn(() => history),
      createQrPayment: vi.fn(() => of(samplePayment({ qrImageUrl: 'test.png' })))
    };
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const comp = TestBed.createComponent(PaymentManagementComponent).componentInstance;
    comp.formMembershipId = 10;
    comp.submitQrCreate();
    comp.submitQrCreate();
    expect(api.getPaymentHistory).toHaveBeenCalledTimes(1);
    history.next({ content: [] });
    history.complete();
    expect(api.createQrPayment).toHaveBeenCalledExactlyOnceWith({ membershipId: 10 });
    expect(comp.activeQrPayment()?.id).toBe(55);
    expect(comp.submitting()).toBe(false);
  });

  it('ignores a late status response after the payment dialog is closed', () => {
    const result = new Subject<PaymentDto>();
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent], providers: [
      provideHttpClient(), provideRouter([]),
      { provide: GymApiService, useValue: { getSepayStatus, getPaymentById: () => result } }
    ] });
    const comp = TestBed.createComponent(PaymentManagementComponent).componentInstance;
    comp.viewQrPayment(samplePayment());
    comp.closeQrViewModal();
    result.next(samplePayment());
    expect(comp.activeQrPayment()).toBeNull();
  });

  it('removes payment instructions in both open dialogs when a pending transfer needs review', () => {
    const pending = samplePayment({ qrImageUrl: 'data:image/png;base64,AA==' });
    const disputed = { ...pending, needsReview: true };
    const api = {
      getPaymentById: vi.fn(() => of(disputed)),
      getSepayStatus, getPaymentHistory: () => of({ content: [] }),
      getMyMemberships: () => of({ content: [] }),
      getPackages: () => of({ content: [] })
    };
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent, MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    for (const fixture of [TestBed.createComponent(PaymentManagementComponent), TestBed.createComponent(MemberPaymentComponent)]) {
      fixture.detectChanges();
      const page = fixture.componentInstance;
      if (page instanceof PaymentManagementComponent) page.viewQrPayment(pending);
      else page.openQrModal(pending);
      fixture.detectChanges();
      const dialog = fixture.nativeElement.querySelector('.gp-modal-body');
      expect(dialog.textContent).toContain(pending.bankAccountNo);
      if (page instanceof PaymentManagementComponent) page.refreshQrStatus(false);
      else page.checkQrNow();
      fixture.detectChanges();
      expect(dialog.querySelector('img')).toBeNull();
      expect(dialog.textContent).not.toContain(pending.bankAccountNo);
      expect(dialog.textContent).toContain(page.i18n.t('memberPay.awaitingReconciliation'));
      fixture.destroy();
    }
  });

  it('distinguishes demo receipts and cancelled orders from verified payments and failed attempts', () => {
    const content = [
      samplePayment({ id: 1, method: 'MB_BANK', provider: 'DEMO', status: 'SUCCESS', membershipStatus: 'ACTIVE' }),
      samplePayment({ id: 2, method: 'MB_BANK', provider: 'SEPAY', status: 'SUCCESS', membershipStatus: 'ACTIVE' }),
      samplePayment({ id: 3, status: 'FAILED', membershipStatus: 'CANCELLED' }),
      samplePayment({ id: 4, status: 'FAILED', membershipStatus: 'PENDING' })
    ];
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent, MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]),
      { provide: GymApiService, useValue: {
        getSepayStatus, getPaymentHistory: () => of({ content }),
        getMyMemberships: () => of({ content: [] }),
        getPackages: () => of({ content: [] })
      } }
    ] });
    for (const fixture of [TestBed.createComponent(PaymentManagementComponent), TestBed.createComponent(MemberPaymentComponent)]) {
      fixture.detectChanges();
      const rows = fixture.nativeElement.querySelectorAll('tbody tr');
      expect(rows).toHaveLength(4);
      expect(rows[0].textContent).toContain('Dữ liệu mẫu');
      expect(rows[1].textContent).toContain('MB Bank QR');
      expect(rows[1].textContent).toContain('Thành công');
      expect(rows[2].textContent).toContain('Đơn đã hủy');
      expect(rows[3].textContent).toContain('Thất bại');
    }
  });

  it('offers no refund or manual debit on verified receipts', () => {
    const admin = signal(true);
    const payment = samplePayment({ status: 'SUCCESS', method: 'MB_BANK', provider: 'SEPAY', membershipStatus: 'ACTIVE' });
    const api = {getSepayStatus, getPaymentHistory: () => of({content: [payment]})};
    TestBed.configureTestingModule({imports: [PaymentManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), {provide: AuthService, useValue: {isAdmin: admin}},
      {provide: GymApiService, useValue: api}
    ]});
    const fixture = TestBed.createComponent(PaymentManagementComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    expect(page.action()).toBeNull();
    expect(fixture.nativeElement.querySelector('tbody button')).toBeNull();
    expect(fixture.nativeElement.querySelector('input[name=adjustment]')).toBeNull();
  });

  it('keeps unsupported legacy receipts read-only while exposing both return filters', () => {
    const content = [
      samplePayment({ status: 'SUCCESS', method: 'MB_BANK' }),
      samplePayment({ status: 'REVIEW_REQUIRED', method: 'MB_BANK', receivedAmount: 2200000 }),
      samplePayment({ status: 'REFUND_PENDING', method: 'MB_BANK' }),
      samplePayment({ status: 'REFUNDED', method: 'MB_BANK', simulatedRefund: true })
    ];
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: AuthService, useValue: { isAdmin: () => true } },
      { provide: GymApiService, useValue: { getSepayStatus, getPaymentHistory: () => of({ content }) } }
    ] });
    const fixture = TestBed.createComponent(PaymentManagementComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('tbody tr')).toHaveLength(4);
    expect(fixture.nativeElement.querySelector('tbody').textContent).toContain('Không chuyển tiền');
    expect(fixture.nativeElement.querySelectorAll('tbody button')).toHaveLength(0);
    expect(fixture.nativeElement.querySelectorAll('option[value^="REFUND"]')).toHaveLength(2);
  });

  it('separates an overdue registration without letting staff decide the bank result', () => {
    const admin = signal(false);
    const disputed = samplePayment({ status: 'EXPIRED', method: 'MB_BANK', provider: 'SEPAY',
      membershipStatus: 'PENDING', needsReview: true, orderExpiresAt: '2001-01-01T00:00:00' });
    const api = {
      getSepayStatus, getPaymentHistory: () => of({ content: [disputed] }),
      closeReviewedOrder: vi.fn(() => of({})),
      reconcilePayment: vi.fn(() => of(disputed))
    };
    TestBed.configureTestingModule({ imports: [PaymentManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: AuthService, useValue: { isAdmin: admin } },
      { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(PaymentManagementComponent);
    const panel = fixture.componentInstance;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('tbody button')).toHaveLength(0);
    panel.openAction('closeReview', disputed);
    expect(panel.action()).toBeNull();
    admin.set(true);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('tbody button')).toHaveLength(2);
    panel.openAction('closeReview', disputed);
    panel.submitAction();
    expect(api.closeReviewedOrder).not.toHaveBeenCalled();
    panel.detail = 'Bank review kept open';
    panel.submitAction();
    expect(api.closeReviewedOrder).toHaveBeenCalledWith(disputed.membershipId, 'Bank review kept open');
    expect(api.reconcilePayment).not.toHaveBeenCalled();
    expect(panel.action()).toBeNull();
  });

  it('shows the latest verified member total even when an older dashboard request finishes last', () => {
    const stale = new Subject();
    const dashboard = (totalPaidAmount: number) => ({
      member: { totalPaidAmount, upcomingBookings: [], recentPayments: [] }
    });
    const getDashboardStats = vi.fn().mockReturnValueOnce(of(dashboard(0)))
      .mockReturnValueOnce(stale).mockReturnValue(of(dashboard(2400000)));
    TestBed.configureTestingModule({ imports: [MemberPortalDashboardComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: { getDashboardStats } },
      { provide: AuthService, useValue: { currentUser: () => null } }
    ] });
    const fixture = TestBed.createComponent(MemberPortalDashboardComponent);
    fixture.detectChanges();
    fixture.componentInstance.loadData(true);
    window.dispatchEvent(new Event('gym-change'));
    stale.next(dashboard(0));
    fixture.detectChanges();
    const total = fixture.nativeElement.querySelector('.gp-kpi-card:last-child .gp-kpi-value');
    expect(total.textContent.replace(/\D/g, '')).toBe('2400000');
  });

  it('runs a manual check after an in-flight poll and stops once the server confirms payment', () => {
    const payment = samplePayment({ method: 'MB_BANK' });
    const poll = new Subject<PaymentDto>();
    const verified = { ...payment, status: 'SUCCESS', membershipStatus: 'ACTIVE' };
    const getPaymentById = vi.fn().mockReturnValueOnce(poll).mockReturnValue(of(verified));
    const createQrPayment = vi.fn(() => of(payment));
    const getPaymentHistory = vi.fn(() => of({ content: [verified] }));
    const success = vi.fn();
    TestBed.configureTestingModule({ imports: [MemberPaymentComponent], providers: [provideRouter([]),
      { provide: GymApiService, useValue: {
        createQrPayment, getPaymentById, getSepayStatus, getPaymentHistory, getPackages: () => of({ content: [] }),
        getMyMemberships: () => of({ content: [{ id: payment.membershipId, status: 'ACTIVE', validForUse: true }] })
      } },
      { provide: ToastService, useValue: { success } }
    ] });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    const page = fixture.componentInstance;
    const order = { id: payment.membershipId, status: 'PENDING' } as MembershipDto;
    page.payMembershipQr(order);
    page.closeQrModal();
    page.payMembershipQr(order);
    expect(createQrPayment).toHaveBeenCalledTimes(1);
    expect(getPaymentHistory).not.toHaveBeenCalled();
    expect(page.activeQrPayment()?.id).toBe(payment.id);
    page.checkQrNow();
    page.checkQrNow(true);
    page.checkQrNow(true);
    expect(getPaymentById).toHaveBeenCalledTimes(1);
    poll.next(payment);
    expect(success).not.toHaveBeenCalled();
    poll.complete();
    expect(getPaymentById).toHaveBeenCalledTimes(2);
    expect(page.activeQrPayment()).toBeNull();
    expect(page.trackedQr()).toBeNull();
    expect(page.activeMembership()?.id).toBe(payment.membershipId);
    expect(getPaymentHistory).toHaveBeenCalledTimes(1);
    expect(success).toHaveBeenCalledTimes(1);
    fixture.destroy();
  });

  it('continues checking after closing the QR and refreshes the membership on verified payment', () => {
    vi.useFakeTimers();
    try {
      let payment = samplePayment({ method: 'MB_BANK', qrImageUrl: 'data:image/png;base64,AA==' });
      const getPaymentById = vi.fn(() => of(payment));
      const success = vi.fn();
      TestBed.configureTestingModule({
        imports: [MemberPaymentComponent],
        providers: [
          provideRouter([]),
          { provide: ToastService, useValue: { success } },
          { provide: GymApiService, useValue: {
            getPackages: () => of({ content: [] }),
            getSepayStatus, getPaymentHistory: () => of({ content: [payment] }),
            getMyMemberships: () => of({ content: [{
              id: payment.membershipId, status: payment.membershipStatus, validForUse: payment.status === 'SUCCESS',
              startDate: '2026-12-01', endDate: '2026-12-30', durationDays: 30, groupClasses: true
            }] }),
            getPaymentById
          } }
        ]
      });
      const fixture = TestBed.createComponent(MemberPaymentComponent);
      const page = fixture.componentInstance;
      fixture.detectChanges();
      vi.advanceTimersByTime(0);
      expect(getPaymentById).toHaveBeenCalledWith(payment.id);
      page.openQrModal(payment);
      page.closeQrModal();
      vi.advanceTimersByTime(3000);
      expect(page.activeQrPayment()).toBeNull();
      expect(page.pendingMembership()?.id).toBe(payment.membershipId);
      expect(success).not.toHaveBeenCalled();
      payment = { ...payment, status: 'SUCCESS', membershipStatus: 'ACTIVE' };
      vi.advanceTimersByTime(3000);
      expect(page.pendingMembership()).toBeNull();
      expect(page.activeMembership()?.id).toBe(payment.membershipId);
      expect(page.payments()[0].status).toBe('SUCCESS');
      fixture.detectChanges();
      const result = fixture.nativeElement.querySelector('.gp-alert-success');
      expect(result.textContent).toContain('Thanh toán thành công');
      expect(result.querySelector('a[href="/portal/my-qr"]')).toBeTruthy();
      expect(result.querySelector('a[href="/portal/dashboard"]')).toBeTruthy();
      expect(result.querySelector('a[href^="/portal/booking"]')).toBeTruthy();
      page.memberships.update(list => list.map(pass => ({ ...pass, groupClasses: false })));
      fixture.detectChanges();
      expect(result.querySelector('a[href^="/portal/booking"]')).toBeNull();
      page.memberships.update(list => list.map(pass => ({ ...pass, validForUse: false })));
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.gp-alert-success')).toBeNull();
      expect(success).toHaveBeenCalledTimes(1);
      vi.advanceTimersByTime(9000);
      expect(getPaymentById).toHaveBeenCalledTimes(3);
      fixture.destroy();
    } finally {
      vi.useRealTimers();
    }
  });

  it('retries a failed status check on focus without overlapping or reopening the modal', () => {
    const payment = samplePayment({ method: 'MB_BANK', qrImageUrl: 'data:image/png;base64,AA==' });
    const pending = new Subject<PaymentDto>();
    const getPaymentById = vi.fn().mockReturnValueOnce(throwError(() => new Error('offline')))
      .mockReturnValue(pending);
    const success = vi.fn();
    TestBed.configureTestingModule({
      imports: [MemberPaymentComponent],
      providers: [
        provideRouter([]),
        { provide: GymApiService, useValue: { getSepayStatus, getPaymentById } },
        { provide: ToastService, useValue: { success } }
      ]
    });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    const page = fixture.componentInstance;
    page.openQrModal(payment);
    page.checkQrNow();
    page.closeQrModal();
    page.refreshOnReturn();
    page.refreshOnReturn();
    expect(getPaymentById).toHaveBeenCalledTimes(2);
    pending.next(payment);
    expect(page.activeQrPayment()).toBeNull();
    expect(success).not.toHaveBeenCalled();
    fixture.destroy();
    expect(pending.observed).toBe(false);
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
            getSepayStatus, getPaymentHistory: () => of({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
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

    const expiredOrder = samplePayment({ orderExpiresAt: new Date(Date.now() - 1000).toISOString() });
    for (const invalid of [paidSuccess, cancelledFailed, reviewRequired, expiredStatus, pastExpiryTime, expiredOrder, cancelledMembership]) {
      expect(memberComp.canOpenQr(invalid)).toBe(false);
      expect(adminComp.canOpenQr(invalid)).toBe(false);
    }

    adminComp.viewQrPayment(validPending);
    expect(fetchedPaymentId).toBe(55);
    expect(adminComp.activeQrPayment()?.qrImageUrl).toBe('https://img.vietqr.io/image/test.png');
    memberComp.ngOnDestroy();
  });
});

describe('Live calendar updates', () => {
  it('loads registrations and sessions for the selected member only and pages each section independently', () => {
    const member = { id: 13, memberCode: 'DEMO-13', fullName: 'Phan Gia Bảo', status: 'ACTIVE' };
    const api = {
      getMembers: () => of({ content: [member] }),
      getMemberships: vi.fn(() => of({ content: [
        { id: 3, packageName: 'PT Premium', status: 'ACTIVE', validForUse: true, ptSessionsRemaining: 2, ptSessionsIncluded: 5 },
        { id: 2, packageName: 'Yoga Plus', status: 'EXPIRED', startDate: '2026-01-01', endDate: '2026-01-31' }
      ], page: 0, totalPages: 1, totalElements: 2 })),
      getBookings: vi.fn(({ page }: { page: number }) => of({ content: [
        { id: page + 1, scheduleTitle: page ? 'Yoga morning' : 'Strength', trainerName: 'Minh', roomName: 'Studio',
          createdAt: '2026-12-20T09:10:11', status: 'COMPLETED', startTime: '2026-12-24T09:00:00', endTime: '2026-12-24T10:00:00' }
      ], page, size: 5, totalPages: 2, totalElements: 6 }))
    };
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: { isAdmin: () => true } }
    ] });
    const fixture = TestBed.createComponent(MemberManagementComponent);
    fixture.detectChanges();
    expect(api.getMemberships).not.toHaveBeenCalled();
    expect(api.getBookings).not.toHaveBeenCalled();
    fixture.nativeElement.querySelector('.member-details-link').click();
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector('[role=dialog]');
    expect(api.getMemberships).toHaveBeenCalledWith(expect.objectContaining({ memberId: 13, page: 0 }));
    expect(api.getBookings).toHaveBeenCalledWith(expect.objectContaining({ memberId: 13, page: 0 }));
    for (const text of ['PT Premium', '2/5', 'Yoga Plus', 'Strength', 'Minh', 'Studio', '20/12/2026 09:10:11']) {
      expect(dialog.textContent).toContain(text);
    }
    fixture.componentInstance.loadDetails('bookings', 1);
    fixture.detectChanges();
    expect(api.getMemberships).toHaveBeenCalledTimes(1);
    expect(dialog.textContent).toContain('Yoga morning');
    expect(dialog.textContent).not.toContain('Strength');
    dialog.querySelector('.gp-modal-close').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role=dialog]')).toBeNull();
  });

  it('discards late member details, handles empty and failed requests, and keeps the detail button admin-only', () => {
    const first = new Subject<unknown>();
    const empty = { content: [], page: 0, totalElements: 0, totalPages: 0 };
    const admin = signal(false);
    const api = {
      getMembers: () => of({ content: [{ id: 1, fullName: 'Loan', status: 'ACTIVE' }, { id: 2, fullName: 'An', status: 'ACTIVE' }] }),
      getMemberships: vi.fn().mockReturnValueOnce(first)
        .mockReturnValueOnce(throwError(() => ({ error: { message: 'Test error' } }))).mockReturnValue(of(empty)),
      getBookings: () => of(empty)
    };
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: { isAdmin: admin } }
    ] });
    const fixture = TestBed.createComponent(MemberManagementComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.member-details-link')).toBeNull();
    admin.set(true);
    page.openDetails(page.members()[0]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.member-details [role=status]')).toBeTruthy();
    page.openDetails(page.members()[1]);
    first.next({ ...empty, content: [{ packageName: 'Wrong pass' }] });
    first.complete();
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector('[role=dialog]');
    expect(dialog.textContent).toContain('Test error');
    dialog.querySelector('[role=alert] button').click();
    fixture.detectChanges();
    expect(dialog.textContent).not.toContain('Wrong pass');
    expect(dialog.textContent).toContain(page.i18n.t('member.noRegistrations'));
    expect(dialog.textContent).toContain(page.i18n.t('bookHistory.noBookingsYet'));
  });

  it('updates a member in place without replacing the focused action on a background refresh', () => {
    const member = { id: 13, memberCode: 'DEMO-13', fullName: 'Phan Gia Bảo', status: 'ACTIVE' };
    const getMembers = vi.fn().mockReturnValueOnce(of({ content: [member] }))
      .mockReturnValueOnce(of({ content: [{ ...member, fullName: 'Phan Gia Bảo (updated)' }] }));
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: { getMembers } }
    ] });
    const fixture = TestBed.createComponent(MemberManagementComponent);
    fixture.detectChanges();
    const action = fixture.nativeElement.querySelector('tbody button[popovertarget]');
    action.focus();
    window.dispatchEvent(new Event('gym-change'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('tbody').textContent).toContain('Phan Gia Bảo (updated)');
    expect(document.activeElement).toBe(action);
  });

  it('excludes PT without a rate or eligible plans when staff book for a member', () => {
    const slots = [
      { id: 1, personalTraining: false, ptBookingReady: false },
      { id: 2, personalTraining: true, ptBookingReady: true, ptPackageIds: [9] },
      { id: 3, personalTraining: true, ptBookingReady: true, ptPackageIds: [] },
      { id: 4, personalTraining: true, ptBookingReady: false }
    ];
    const api = {
      getMembers: () => of({ content: [] }), getSchedules: () => of({ content: slots }),
      getBookings: () => of({ content: [] })
    };
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const view = TestBed.createComponent(BookingManagementComponent).componentInstance;
    view.openCreateModal();
    expect(view.openSchedules().map(slot => slot.id)).toEqual([1, 2]);
    view.formScheduleId = 2;
    slots[1] = { ...slots[1], ptBookingReady: false };
    window.dispatchEvent(new Event('gym-change'));
    expect(view.formScheduleId).toBeNull();
    expect(view.openSchedules().map(slot => slot.id)).toEqual([1]);
  });

  it('keeps the latest search when an older list refresh finishes late', () => {
    const oldPage = new Subject<unknown>();
    const search = () => vi.fn().mockReturnValueOnce(oldPage).mockReturnValueOnce(
      of({ content: [{ id: 13 }], totalElements: 1, totalPages: 1 })
    );
    const api = {
      getMembers: search(), getMemberships: search(), getPaymentHistory: search(), getCheckInHistory: search()
    };
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: { ...api, getSepayStatus } }]
    });
    const members = TestBed.createComponent(MemberManagementComponent).componentInstance;
    const passes = TestBed.createComponent(MembershipManagementComponent).componentInstance;
    const payments = TestBed.createComponent(PaymentManagementComponent).componentInstance;
    const visits = TestBed.createComponent(QrCheckinComponent).componentInstance;
    for (const view of [members, passes, payments, visits]) {
      view.ngOnInit();
      view.keyword = ' phan gia bảo ';
      view.search();
    }
    oldPage.next({ content: [], totalElements: 0, totalPages: 0 });
    for (const request of Object.values(api)) {
      expect(request).toHaveBeenLastCalledWith(expect.objectContaining({ keyword: 'phan gia bảo', page: 0 }));
    }
    for (const rows of [members.members(), passes.items(), payments.payments(), visits.history()]) {
      expect(rows.map(row => row.id)).toEqual([13]);
    }
  });

  it('lets staff choose a plan after creating a member without requesting a QR or submitting an order', () => {
    const api = {
      createMember: vi.fn(() => of({ id: 14, fullName: 'Lan' })),
      getMembers: () => of({ content: [] }),
      getPackages: vi.fn().mockReturnValueOnce(throwError(() => new Error('offline')))
        .mockReturnValue(of({ content: [{ id: 23 }] })),
      createMembership: vi.fn(), getMemberQr: vi.fn()
    };
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(MemberManagementComponent);
    const page = fixture.componentInstance;
    page.openCreateModal();
    Object.assign(page.memberForm, { fullName: 'Lan', email: 'lan@example.com', password: 'sample-test' });
    fixture.detectChanges();
    const optional = fixture.nativeElement.querySelector('.optional-profile');
    expect(optional.open).toBe(false);
    optional.querySelector('summary').click();
    page.memberForm.notes = 'Morning sessions';
    fixture.detectChanges();
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    expect(page.formModalOpen()).toBe(false);
    expect(page.assignModalOpen()).toBe(true);
    expect(page.selectedMember()?.id).toBe(14);
    expect(page.packageLoadFailed()).toBe(true);
    page.loadPackages();
    expect(page.activePackages().map(p => p.id)).toEqual([23]);
    expect(api.createMember).toHaveBeenCalledTimes(1);
    expect(api.createMember).toHaveBeenCalledWith(expect.objectContaining({ notes: 'Morning sessions' }));
    page.closeModals();
    expect(api.createMembership).not.toHaveBeenCalled();
    expect(api.getMemberQr).not.toHaveBeenCalled();
  });

  it('loads the full catalogue and tells staff that a new proposal needs member confirmation', () => {
    const api = {
      getPackages: (page: { page: number }) => of({ content: [{ id: page.page + 1 }], page: page.page, totalPages: 2 }),
      createMembership: vi.fn(() => of({ awaitingConfirmation: true })),
      getMembers: () => of({ content: [] })
    };
    const success = vi.fn();
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api },
      { provide: ToastService, useValue: { success } }, { provide: I18nService, useValue: { t: (key: string) => key } }
    ] });
    const view = TestBed.createComponent(MemberManagementComponent).componentInstance;
    view.openAssignModal({ id: 12, hasActiveMembership: true } as MemberDto);
    expect(view.assignModalOpen()).toBe(false);
    expect(api.createMembership).not.toHaveBeenCalled();
    view.openAssignModal({ id: 13 } as MemberDto);
    expect(view.activePackages().map(pkg => pkg.id)).toEqual([1, 2]);
    view.assignPackageId = 2;
    view.submitAssignPackage();
    expect(api.createMembership).toHaveBeenCalledWith(expect.objectContaining({ memberId: 13, packageId: 2 }));
    expect(success).toHaveBeenCalledWith('membership.toastCreatedTitle', 'membership.toastCreatedMsg');
  });

  it('refreshes the member profile after a change but preserves an unsaved edit', () => {
    let name = 'Before';
    const api = { getMyMemberProfile: vi.fn(() => of({ fullName: name })) };
    TestBed.configureTestingModule({ imports: [MemberProfileComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(MemberProfileComponent);
    fixture.detectChanges();
    name = 'Updated';
    document.dispatchEvent(new Event('visibilitychange'));
    expect(fixture.componentInstance.form.fullName).toBe(name);
    fixture.componentInstance.form.fullName = 'Editing';
    window.dispatchEvent(new Event('gym-change'));
    expect(fixture.componentInstance.form.fullName).toBe('Editing');
    expect(api.getMyMemberProfile).toHaveBeenCalledTimes(2);
  });

  it('refreshes on connection and reconnection, batches changes and ignores heartbeats', () => {
    vi.useFakeTimers();
    try {
      TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
      const http = TestBed.inject(HttpTestingController);
      const refresh = vi.fn();
      const subscription = TestBed.inject(ApiService).changes().subscribe(refresh);
      const stream = () => http.expectOne(req => req.url.endsWith('/activity/events'));
      const first = stream();
      expect(first.request.headers.get('Accept')).toBe('text/event-stream');
      let text = '';
      function receive(chunk: string) {
        text += chunk;
        first.event({ type: HttpEventType.DownloadProgress, loaded: text.length, partialText: text });
      }
      receive('data:ready\n\n');
      vi.advanceTimersByTime(150);
      expect(refresh).toHaveBeenCalledTimes(1);
      receive(':keepalive\n\ndata:ref');
      vi.advanceTimersByTime(150);
      expect(refresh).toHaveBeenCalledTimes(1);
      receive('resh\n\n');
      receive('data:refresh\n\n');
      vi.advanceTimersByTime(150);
      expect(refresh).toHaveBeenCalledTimes(2);
      first.flush(text);
      vi.advanceTimersByTime(500);
      const next = stream();
      next.event({ type: HttpEventType.DownloadProgress, loaded: 12, partialText: 'data:ready\n\n' });
      vi.advanceTimersByTime(150);
      expect(refresh).toHaveBeenCalledTimes(3);
      subscription.unsubscribe();
      expect(next.cancelled).toBe(true);
      http.verify();
    } finally { vi.useRealTimers(); }
  });
});

describe('Trainer portal, attendance and session pay', () => {
  const attendee = { bookingId: 26, packageId: 8, packageName: 'Gói cũ', memberCode: 'M26', memberName: 'Minh', status: 'BOOKED',
    sessionPay: null, legacyCommission: null, report: null, hasCheckIn: true, hasCheckOut: true };
  const overview = { trainerId: 7, name: 'Coach', userId: 41, sessionRate: 120000, totalPay: 0, completed: 0, absent: 0,
    allPackages: false, packages: [
      { id: 1, name: 'PT 5', code: 'PT05', durationDays: 30, sessions: 5, assigned: true },
      { id: 2, name: 'PT 10', code: 'PT10', durationDays: 60, sessions: 10, assigned: false }
    ],
    lessons: [{ id: 4, title: 'PT morning', personalTraining: true, capacity: 1,
      startTime: '2025-01-01T09:00:00', endTime: '2025-01-01T10:00:00', status: 'SCHEDULED',
      attendees: [attendee] }] };

  function portal(admin = false) {
    const api = {
      getTrainers: vi.fn(() => of({ content: [{ id: 7, fullName: 'Coach' }] })),
      getUsers: vi.fn(() => of({ content: [
        { id: 41, fullName: 'Current', status: 'ACTIVE', profileLinked: true },
        { id: 42, fullName: 'Other', status: 'ACTIVE', profileLinked: true },
        { id: 43, fullName: 'Locked', status: 'LOCKED', profileLinked: false },
        { id: 44, fullName: 'Available', status: 'ACTIVE', profileLinked: false }
      ], last: true, totalPages: 1, page: 0 })),
      workHours: vi.fn(() => of([])),
      getPtOverview: vi.fn(() => of(overview)),
      setPtSettings: vi.fn(() => of({})),
      setPtPackages: vi.fn(() => of({})),
      ptAttendance: vi.fn(() => of({})),
      trainerAbsent: vi.fn(() => of({}))
    };
    const auth = {
      isAdmin: () => admin,
      currentUser: () => ({ email: 'coach@example.test', phone: null }),
      changePassword: vi.fn(() => of(undefined))
    };
    TestBed.configureTestingModule({ imports: [TrainerPortalComponent], providers: [
      provideHttpClient(), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: auth }
    ] });
    const fixture = TestBed.createComponent(TrainerPortalComponent);
    fixture.detectChanges();
    return { page: fixture.componentInstance, fixture, api, auth };
  }

  it('shows current assignments and counts each member’s monthly bookings under the purchased plan', () => {
    const { page, fixture, api } = portal();
    const data = page.data()!;
    const lesson = data.lessons[0];
    page.data.set({ ...data, lessons: [lesson, { ...lesson, id: 5 },
      { ...lesson, id: 6, status: 'CANCELLED' }, { ...lesson, id: 7, personalTraining: false }] });
    page.section.set('packages');
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('PT05');
    expect(text).not.toContain('PT10');
    expect(text).toContain('Gói cũ');
    expect(text).toContain('Minh');
    expect(page.packageRoster()[0].students).toEqual([{ code: 'M26', name: 'Minh', sessions: 2 }]);
    page.openPackages();
    page.savePackages();
    expect(page.modal()).toBeNull();
    expect(api.setPtPackages).not.toHaveBeenCalled();
  });

  it('reloads available logins in trainer settings and blocks unavailable identities', () => {
    const { page, fixture, api } = portal(true);
    expect(api.getUsers).not.toHaveBeenCalled();
    page.openSettings();
    fixture.detectChanges();
    const choices: HTMLOptionElement[] = Array.from(fixture.nativeElement.querySelectorAll('select[name=userId] option'));
    expect(choices.slice(1).map(o => o.disabled)).toEqual([false, true, true, false]);
    page.saveSettings();
    expect(api.getUsers).toHaveBeenCalledTimes(2);
  });

  it('saves custom assignments for the selected trainer and can restore automatic access', () => {
    const { page, fixture, api } = portal(true);
    page.section.set('packages');
    page.openPackages();
    fixture.detectChanges();
    const boxes = fixture.nativeElement.querySelectorAll('[role="dialog"] input[type="checkbox"]');
    expect(boxes.length).toBe(3);
    expect(boxes[1].checked).toBe(true);
    boxes[1].click();
    boxes[2].click();
    page.savePackages();
    expect(api.setPtPackages).toHaveBeenCalledWith(7, false, [2]);
    expect(page.modal()).toBeNull();
    page.openPackages();
    page.allPackages = true;
    page.savePackages();
    expect(api.setPtPackages).toHaveBeenLastCalledWith(7, true, []);
  });

  it('enforces all staff, trainer and member routes for each signed-in role', () => {
    let role = 'EMPLOYEE';
    const auth = { currentUser: () => ({ role }), redirectByRole: vi.fn() };
    TestBed.configureTestingModule({ providers: [{ provide: AuthService, useValue: auth }] });
    const children = routes.find(r => r.children)!.children!;
    const permissions = [
      { roles: ['TRAINER'], paths: ['trainer/dashboard'] },
      { roles: ['EMPLOYEE'], paths: ['admin/profile'] },
      { roles: ['ADMIN'], paths: ['admin/pt', 'admin/accounts', 'admin/staff', 'admin/reports'] },
      { roles: ['ADMIN', 'EMPLOYEE'], paths: ['admin/dashboard', 'admin/qr-checkin', 'admin/members',
        'admin/memberships', 'admin/bookings', 'admin/schedule', 'admin/trainers', 'admin/rooms',
        'admin/packages', 'admin/payments'] },
      { roles: ['MEMBER'], paths: ['portal/dashboard', 'portal/my-qr', 'portal/booking', 'portal/history',
        'portal/workout-history', 'portal/payment', 'portal/profile'] }
    ];
    for (const { roles, paths } of permissions) for (const path of paths) {
      const route = children.find(r => r.path === path)!;
      expect(route.canActivate).toContain(roleGuard);
      for (role of ['ADMIN', 'EMPLOYEE', 'TRAINER', 'MEMBER']) {
        const result = TestBed.runInInjectionContext(() =>
          roleGuard({ data: route.data } as ActivatedRouteSnapshot, {} as RouterStateSnapshot));
        expect(result, role + ' on ' + path).toBe(roles.includes(role));
      }
    }
  });

  it('shows the signed-in trainer profile and validates matching passwords', async () => {
    const { page, fixture, auth } = portal();
    page.section.set('profile');
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('coach@example.test');
    const form = fixture.nativeElement.querySelector('form');
    const fill = (name: string, value: string) => {
      const field = form.querySelector('input[name="' + name + '"]');
      field.value = value;
      field.dispatchEvent(new Event('input'));
    };
    fill('currentPassword', 'oldPassword');
    fill('newPassword', 'newPassword');
    fill('confirmation', 'otherPassword');
    form.dispatchEvent(new Event('submit'));
    expect(auth.changePassword).not.toHaveBeenCalled();
    fill('confirmation', 'newPassword');
    form.dispatchEvent(new Event('submit'));
    expect(auth.changePassword).toHaveBeenCalledWith('oldPassword', 'newPassword');
  });

  it('distinguishes free, reserved, ongoing and settled lessons on the same calendar', () => {
    const { page } = portal();
    const lesson = page.data()!.lessons[0];
    page.now.set(new Date('2025-01-01T08:30:00').getTime());
    expect(page.lessonState({ ...lesson, attendees: [] })).toBe('open');
    expect(page.lessonState(lesson)).toBe('reserved');
    page.now.set(new Date('2025-01-01T09:30:00').getTime());
    expect(page.lessonState(lesson)).toBe('ongoing');
    page.now.set(new Date('2025-01-01T10:00:00').getTime());
    expect(page.lessonState(lesson)).toBe('pending');
    expect(page.lessonState({ ...lesson, attendees: [] })).toBe('ended');
    expect(page.lessonState({ ...lesson, status: 'COMPLETED' })).toBe('completed');
    expect(page.lessonState({ ...lesson, status: 'CANCELLED' })).toBe('cancelled');
  });

  it('refreshes the admin booking and links to the reported trainer and month before settlement', () => {
    const booking = { id: 26, status: 'BOOKED', personalTraining: true, trainerId: 7,
      startTime: '2025-01-01T09:00:00', endTime: '2025-01-01T10:00:00', ptReport: '' };
    const api = { getBookings: vi.fn(() => of({ content: [{ ...booking }], totalElements: 1, totalPages: 1 })) };
    TestBed.configureTestingModule({ imports: [BookingManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: { isAdmin: () => true } }
    ] });
    const fixture = TestBed.createComponent(BookingManagementComponent);
    fixture.detectChanges();
    booking.ptReport = 'COMPLETED';
    window.dispatchEvent(new Event('gym-change'));
    fixture.detectChanges();
    expect(api.getBookings).toHaveBeenCalledTimes(2);
    const row = fixture.nativeElement.querySelector('tbody tr');
    expect(row.textContent).toContain(fixture.componentInstance.i18n.t('ptPortal.awaitingCheckout'));
    expect(row.querySelector('a').getAttribute('href')).toBe('/admin/pt?trainerId=7&month=2025-01');
    booking.status = 'COMPLETED';
    window.dispatchEvent(new Event('gym-change'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('tbody a')).toBeNull();
  });

  it('opens the correct trainer history even when a different trainer is listed first', () => {
    const api = {
      getTrainers: () => of({ content: [{ id: 99 }, { id: 7 }] }),
      getUsers: () => of({ content: [] }),
      getPtOverview: vi.fn(() => of(overview))
    };
    const queryParamMap = convertToParamMap({ trainerId: '7', month: '2025-01' });
    TestBed.configureTestingModule({ imports: [TrainerPortalComponent], providers: [
      provideHttpClient(), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: { isAdmin: () => true } },
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap } } }
    ] });
    const fixture = TestBed.createComponent(TrainerPortalComponent);
    fixture.detectChanges();
    expect(api.getPtOverview).toHaveBeenCalledWith('2025-01', 7);
    expect(fixture.componentInstance.section()).toBe('history');
    expect(fixture.nativeElement.textContent).toContain('M26');
  });

  it('loads only the signed-in coach roster and submits an attendance report', () => {
    const { page, fixture, api } = portal();
    expect(api.getUsers).not.toHaveBeenCalled();
    expect(api.getTrainers).not.toHaveBeenCalled();
    expect(api.getPtOverview).toHaveBeenCalledWith(page.month(), undefined);
    expect(fixture.nativeElement.querySelector('.attendee .btn-primary').textContent).toContain(page.i18n.t('ptPortal.taught'));
    page.section.set('history');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('M26');
    expect(fixture.nativeElement.textContent).not.toContain('Cấu hình HLV');
    expect(page.paidSessions()).toHaveLength(0);
    expect(fixture.nativeElement.querySelector('.attendee .money')).toBeNull();
    fixture.nativeElement.querySelector('.attendee .btn-primary').click();
    fixture.detectChanges();
    const confirmation = fixture.nativeElement.querySelector('.gp-modal-body').textContent;
    expect(confirmation).toContain('PT morning');
    expect(confirmation).toContain(page.i18n.formatDate(overview.lessons[0].startTime));
    expect(confirmation).toContain(page.i18n.formatTimeRange(overview.lessons[0].startTime, overview.lessons[0].endTime));
    expect(confirmation).toContain(attendee.packageName);
    page.report();
    expect(api.ptAttendance).toHaveBeenCalledWith(26, 'report', 'COMPLETED', undefined);
  });

  it('lets the trainer report after the lesson ends while the visit is still open', () => {
    const { page, fixture, api } = portal();
    const lesson = page.data()!.lessons[0];
    const attendee = { ...lesson.attendees[0], hasCheckOut: false };
    const slot = { ...lesson, attendees: [attendee] };
    page.data.set({ ...page.data()!, lessons: [slot] });
    page.now.set(new Date(slot.endTime).getTime());
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(page.i18n.t('booking.awaitingCheckout'));
    expect(fixture.nativeElement.querySelector('.attendee .btn-primary').disabled).toBe(false);
    page.openAttendance(slot, attendee, 'COMPLETED');
    expect(page.selected()?.attendee).toBe(attendee);
    page.report();
    expect(api.ptAttendance).toHaveBeenCalledExactlyOnceWith(26, 'report', 'COMPLETED', undefined);
  });

  it('waits for check-in during the slot and only allows an absence report if the member never checked in', () => {
    const { page, fixture, api } = portal();
    const lesson = page.data()!.lessons[0];
    const absent = { ...lesson.attendees[0], hasCheckIn: false, hasCheckOut: false };
    const slot = { ...lesson, attendees: [absent] };
    page.data.set({ ...page.data()!, lessons: [slot] });
    page.now.set(new Date('2025-01-01T09:30:00').getTime());
    expect(page.lessonState(slot)).toBe('awaitingCheckIn');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.attendee .btn-primary')).toBeNull();
    page.data.set({ ...page.data()!, lessons: [{ ...slot, personalTraining: false }] });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.attendee').textContent)
      .toContain(page.i18n.t('schedule.lessonState.awaitingCheckIn'));
    page.data.set({ ...page.data()!, lessons: [slot] });
    page.now.set(new Date('2025-01-01T10:00:00').getTime());
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.attendee .btn-primary').disabled).toBe(true);
    expect(fixture.nativeElement.textContent).toContain(page.i18n.t('booking.noCheckIn'));
    page.openAttendance(slot, absent, 'COMPLETED');
    expect(page.selected()).toBeNull();
    fixture.nativeElement.querySelector('.attendee .btn-secondary').click();
    page.report();
    expect(api.ptAttendance).toHaveBeenCalledExactlyOnceWith(26, 'report', 'NO_SHOW', undefined);
  });

  it('only submits a configured whole non-negative rate and a trainer login', () => {
    const { page, api } = portal(true);
    for (const rate of [null, -1, 1.5]) {
      page.settings.sessionRate = rate;
      page.saveSettings();
    }
    expect(api.setPtSettings).not.toHaveBeenCalled();
    page.settings.sessionRate = 0;
    page.saveSettings();
    expect(api.setPtSettings).toHaveBeenCalledWith(7, { userId: 41, sessionRate: 0 });
  });

  it('itemizes verified no-show pay with the percentage saved for the booking', () => {
    const { page, fixture } = portal();
    const data = page.data()!;
    const lesson = data.lessons[0];
    const attendee = { ...lesson.attendees[0], status: 'NO_SHOW' as const, sessionPay: 150000, noShowPercent: 50 };
    page.data.set({ ...data, absent: 1, totalPay: 150000, lessons: [{ ...lesson, attendees: [attendee] }] });
    page.section.set('pay');
    fixture.detectChanges();
    expect(page.paidSessions()).toHaveLength(1);
    const row = fixture.nativeElement.querySelector('.attendee').textContent;
    expect(row).toContain(page.i18n.t('ptPortal.memberAbsent'));
    expect(row).toContain('50%');
  });

  it('displays the server total and itemizes confirmed sessions separately from legacy earnings', () => {
    const { page, fixture } = portal();
    const data = page.data()!;
    const lesson = data.lessons[0];
    const b = lesson.attendees[0];
    page.data.set({ ...data, completed: 2, absent: 1, totalPay: 150000, lessons: [
      { ...lesson, attendees: [{ ...b, status: 'COMPLETED', sessionPay: 150000 }] },
      { ...lesson, id: 5, attendees: [{ ...b, bookingId: 27, status: 'COMPLETED', legacyCommission: 40000 }] },
      { ...lesson, id: 6, attendees: [{ ...b, bookingId: 28, status: 'NO_SHOW' }] }
    ] });
    page.section.set('pay');
    fixture.detectChanges();
    expect(page.paidSessions()).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('.metrics').textContent).toContain(page.i18n.formatCurrencyVnd(150000));
    expect(fixture.nativeElement.querySelectorAll('.attendee')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('img.qr')).toBeNull();
  });

  it('clears the roster when the trainer loses access during a refresh', () => {
    const { page, fixture, api } = portal();
    api.getPtOverview.mockReturnValueOnce(throwError(() => ({ status: 403, error: { message: 'Đã gỡ liên kết' } })));
    window.dispatchEvent(new Event('focus'));
    fixture.detectChanges();
    expect(page.data()).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('M26');
    expect(fixture.nativeElement.textContent).toContain('Đã gỡ liên kết');
  });

  it('requires checkout for admin verification and shows the staff confirmation state immediately', () => {
    const { page, fixture, api } = portal(true);
    const data = page.data()!;
    const lesson = data.lessons[0];
    const pending = { ...lesson.attendees[0], report: 'COMPLETED' as const, hasCheckOut: false };
    page.section.set('history');
    page.data.set({ ...data, lessons: [{ ...lesson, attendees: [pending] }] });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.attendee .btn-primary').disabled).toBe(true);
    expect(fixture.nativeElement.querySelector('.attendee').textContent).toContain(page.i18n.t('ptPortal.awaitingCheckout'));
    page.openAttendance(lesson, pending, 'COMPLETED');
    expect(page.modal()).toBeNull();
    expect(api.ptAttendance).not.toHaveBeenCalled();

    const due = { ...pending, hasCheckOut: true };
    page.data.set({ ...data, lessons: [{ ...lesson, attendees: [due] }] });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.attendee').textContent).toContain(page.i18n.t('ptPortal.awaitingStaff'));
    fixture.nativeElement.querySelector('.attendee .btn-primary').click();
    page.report();
    expect(api.ptAttendance).not.toHaveBeenCalled();
    page.reason = 'Verified check-out';
    page.report();
    expect(api.ptAttendance).toHaveBeenCalledExactlyOnceWith(26, 'verify', 'COMPLETED', 'Verified check-out');
  });

  it('requires a reason before restoring a session for an absent trainer', () => {
    const { page, api } = portal(true);
    const lesson = page.data()!.lessons[0];
    const attendee = lesson.attendees[0];
    page.selected.set({lesson, attendee});
    page.outcome = 'TRAINER_ABSENT';
    page.reason = ' ';
    page.report();
    expect(api.trainerAbsent).not.toHaveBeenCalled();
    page.reason = 'Trainer did not arrive';
    page.report();
    expect(api.trainerAbsent).toHaveBeenCalledExactlyOnceWith(attendee.bookingId, 'Trainer did not arrive');
  });

  it('hides invalid actions on a historical PT report and a booking past the cancellation limit', () => {
    const row = { status: 'BOOKED', scheduleTitle: 'PT', startTime: '2025-01-01T09:00:00',
      endTime: '2025-01-01T10:00:00', memberCanCancel: false };
    const content = [
      { ...row, id: 7, personalTraining: true, ptReport: 'COMPLETED', missingPtTerms: true },
      { ...row, id: 8, personalTraining: false }
    ];
    TestBed.configureTestingModule({ imports: [MemberHistoryComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: { getMyBookings: () => of({ content }) } },
      { provide: AuthService, useValue: { isMember: () => true } }
    ] });
    const fixture = TestBed.createComponent(MemberHistoryComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('tbody tr')).toHaveLength(2);
    expect(fixture.nativeElement.querySelector('tbody button')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain(TestBed.inject(I18nService).t('bookHistory.needsStaffReview'));
  });

  it('shows the member a read-only status before and after staff confirmation', () => {
    const booking = { id: 26, status: 'BOOKED', scheduleTitle: 'PT morning', trainerName: 'Coach',
      membershipId: 72, packageName: 'PT Diamond', hasCheckIn: false, hasCheckOut: false, createdAt: '2024-12-27T15:30:45',
      startTime: '2025-01-01T09:00:00', endTime: '2025-01-01T10:00:00', personalTraining: true, ptReport: 'COMPLETED' };
    const api = {
      getMyBookings: () => of({ content: [booking] }),
      confirmPt: vi.fn(),
    };
    TestBed.configureTestingModule({ imports: [MemberHistoryComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: { isMember: () => true } }
    ] });
    const fixture = TestBed.createComponent(MemberHistoryComponent);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    expect(fixture.nativeElement.querySelector('tbody button')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain(page.i18n.t('booking.noCheckIn'));
    booking.hasCheckIn = true;
    window.dispatchEvent(new Event('gym-change'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('tbody button')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain(page.i18n.t('booking.awaitingCheckout'));
    booking.hasCheckOut = true;
    window.dispatchEvent(new Event('gym-change'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('tbody button')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain(page.i18n.t('ptPortal.awaitingStaff'));
    booking.status = 'COMPLETED';
    window.dispatchEvent(new Event('gym-change'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('tbody button')).toBeNull();
    const row = fixture.nativeElement.querySelector('tbody tr').textContent;
    expect(row).toContain(page.i18n.t('bookHistory.completed'));
    expect(row).toContain('PT Diamond');
    expect(row).toContain('PT morning');
    expect(row).toContain('27/12/2024 15:30:45');
    expect(row).toContain(page.i18n.formatTimeRange(booking.startTime, booking.endTime));
    expect(api.confirmPt).not.toHaveBeenCalled();
  });
});

describe('Weekly schedules and private PT', () => {
  function setupSchedule() {
    const api = {
      getMemberships: vi.fn().mockReturnValue(of({ content: [
        { memberId: 1, memberName: 'An', memberCode: 'HV01', status: 'ACTIVE', packageId: 12 },
        { memberId: 1, memberName: 'An', memberCode: 'HV01', status: 'ACTIVE', packageId: 12 },
        { memberId: 2, memberName: 'Binh', memberCode: 'HV02', status: 'ACTIVE', packageId: 13 }
      ] })),
      getBookings: vi.fn().mockReturnValue(of({ content: [
        { memberId: 1, memberName: 'An', bookingCode: 'B1', status: 'BOOKED', packageId: 12 },
        { memberId: 2, memberName: 'Binh', bookingCode: 'B2', status: 'COMPLETED', packageId: 13 },
        { memberId: 3, memberName: 'Chi', bookingCode: 'B3', status: 'CANCELLED', packageId: 12 }
      ] })),
      getPackages: () => of({ content: [
        { id: 12, name: 'VIP', category: 'PREMIUM', groupClasses: true, ptSessionsIncluded: 4 },
        { id: 13, name: 'PT', category: 'PT_ONLY', groupClasses: false, ptSessionsIncluded: 5 }
      ] }),
      getRooms: () => of({ content: [{ id: 2, name: 'Studio', capacity: 10 }] }),
      getTrainers: () => of({ content: [{ id: 3, fullName: 'Coach' }] }),
      getSchedules: vi.fn(() => of({ content: [] })),
      createWeeklySchedules: vi.fn().mockReturnValue(throwError(() => ({ error: { message: 'Trùng lịch 10/01 (HLV)' } }))),
      createSchedule: vi.fn().mockReturnValue(of({ id: 10 }))
    };
    TestBed.configureTestingModule({
      imports: [ScheduleManagementComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }]
    });
    const fixture = TestBed.createComponent(ScheduleManagementComponent);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    page.openCreateModal();
    Object.assign(page.form, { date: '2032-01-05', title: 'Coaching', startTime: '09:00', endTime: '10:00' });
    fixture.detectChanges();
    return { fixture, page, api };
  }

  it('lists active package members and filters the slot by booked package, excluding cancellations', () => {
    const { fixture, page, api } = setupSchedule();
    page.closeModal();
    fixture.detectChanges();
    const dom = fixture.nativeElement;
    dom.querySelector('.package-members').click();
    fixture.detectChanges();
    expect(api.getMemberships).toHaveBeenCalledWith(expect.objectContaining({ packageId: 12, status: 'ACTIVE' }));
    expect(dom.querySelector('[role=dialog] tbody').textContent).toContain('HV01');
    page.closeRoster();
    page.showSchedules(page.packages()[0]);
    page.schedules.set([{ id: 25, startTime: '2032-03-01T08:00', endTime: '2032-03-01T09:00',
      title: 'Yoga', bookedCount: 2, capacity: 2, status: 'SCHEDULED' } as ScheduleDto]);
    fixture.detectChanges();
    dom.querySelector('.slot-members').click();
    fixture.detectChanges();
    expect(api.getBookings).toHaveBeenCalledWith(expect.objectContaining({ scheduleId: 25 }));
    expect(page.members().map(m => m.memberName)).toEqual(['An']);
    dom.querySelector('.roster-tabs button:last-child').click();
    fixture.detectChanges();
    expect(page.members().map(m => m.memberName)).toEqual(['An', 'Binh']);
    expect(api.getBookings).toHaveBeenCalledTimes(1);
    api.getBookings.mockReturnValueOnce(of({ content: [
      { memberId: 1, memberName: 'An', bookingCode: 'B1', status: 'BOOKED', packageId: 12,
        hasCheckIn: true, hasCheckOut: true, workoutConfirmed: true }
    ] }));
    window.dispatchEvent(new Event('gym-change'));
    fixture.detectChanges();
    expect(dom.querySelector('[role=dialog] tbody').textContent).toContain(page.i18n.t('checkin.successful'));
    expect(page.allPackages()).toBe(true);
  });

  it('clears previous members on failure and retries an empty roster', () => {
    const { page, api } = setupSchedule();
    page.openRoster(page.packages()[0]);
    expect(page.members()).toHaveLength(1);
    api.getMemberships.mockReturnValueOnce(throwError(() => new Error('offline')));
    page.openRoster(page.packages()[1]);
    expect(page.rosterFailed()).toBe(true);
    expect(page.members()).toHaveLength(0);
    api.getMemberships.mockReturnValueOnce(of({ content: [] }));
    page.openRoster(page.packages()[1]);
    expect(page.rosterFailed()).toBe(false);
    expect(page.members()).toHaveLength(0);
  });

  it('returns to the package list on browser Back', async () => {
    const api = {
      getPackages: () => of({ content: [{ id: 12, name: 'VIP', category: 'PREMIUM', groupClasses: true, ptSessionsIncluded: 4 }] }),
      getRooms: () => of({ content: [] }),
      getTrainers: () => of({ content: [] }),
      getSchedules: () => of({ content: [] })
    };
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(), provideLocationMocks(), provideRouter([{ path: 'admin/schedule', component: ScheduleManagementComponent }]),
      { provide: GymApiService, useValue: api }
    ] });
    const harness = await RouterTestingHarness.create('/admin/schedule');
    TestBed.inject(Router).setUpLocationChangeListener();
    const root = harness.routeNativeElement!;
    root.querySelector<HTMLButtonElement>('.package-choice')!.click();
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(root.querySelector('.calendar-nav')).toBeTruthy();
    TestBed.inject(Location).back();
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(root.querySelector('.package-choice')?.textContent).toContain('VIP');
      expect(root.querySelector('.calendar-nav')).toBeNull();
    });
  });

  it('loads schedules only after package selection and resets filters between packages', () => {
    const { fixture, page, api } = setupSchedule();
    page.closeModal();
    fixture.detectChanges();
    expect(api.getSchedules).not.toHaveBeenCalled();
    page.showSchedules(page.packages()[0]);
    expect(api.getSchedules).toHaveBeenCalledWith(expect.objectContaining({
      tier: 'PREMIUM', packageId: 12, availableOnly: undefined, personalTraining: undefined, sortDir: 'desc'
    }));
    page.loadPackages();
    page.showSchedules(page.packages()[1]);
    expect(api.getSchedules).toHaveBeenLastCalledWith(expect.objectContaining({
      tier: 'PT_ONLY', packageId: 13, personalTraining: true
    }));
    page.showSchedules();
    expect(api.getSchedules).toHaveBeenLastCalledWith(expect.objectContaining({
      tier: undefined, packageId: undefined, personalTraining: undefined
    }));
  });

  it('preserves PT filters and catches up on changes held during an admin edit', () => {
    vi.useFakeTimers();
    try {
      const { page, api, fixture } = setupSchedule();
      page.showSchedules();
      page.typeFilter = 'pt';
      page.availableOnly = true;
      api.getSchedules.mockClear();
      window.dispatchEvent(new Event('gym-change'));
      expect(api.getSchedules).not.toHaveBeenCalled();
      page.closeModal();
      vi.advanceTimersByTime(500);
      expect(api.getSchedules).toHaveBeenCalledWith(expect.objectContaining({
        personalTraining: true, availableOnly: true, sortDir: 'asc'
      }));
      page.view.set('week');
      page.search();
      expect(api.getSchedules).toHaveBeenLastCalledWith(expect.objectContaining({
        personalTraining: true, availableOnly: true, fromTime: expect.any(String), toTime: expect.any(String)
      }));
      fixture.destroy();
    } finally { vi.useRealTimers(); }
  });

  it('covers leap February and the Monday–Sunday week across a year boundary', () => {
    const { page } = setupSchedule();
    page.cursor.set('2032-02-17');
    page.view.set('month');
    expect(page.calendar()).toHaveLength(29);
    expect(page.dates().at(-1)).toBe('2032-02-29');
    page.cursor.set('2031-12-31');
    page.view.set('week');
    expect(page.dates()).toHaveLength(7);
    expect(page.dates()[0]).toBe('2031-12-29');
    expect(page.dates().at(-1)).toBe('2032-01-04');
    page.view.set('day');
    expect(page.dates()).toEqual(['2031-12-31']);
  });

  it('defaults to a full one-hour slot within opening hours even when the gym is closed', () => {
    vi.useFakeTimers();
    try {
      const { page, fixture } = setupSchedule();
      for (const [now, start, end] of [
        ['05:59', '06:00', '07:00'], ['13:10', '13:00', '14:00'], ['23:30', '21:00', '22:00']
      ]) {
        vi.setSystemTime(new Date('2032-01-04T' + now));
        page.openCreateModal();
        expect(page.form).toMatchObject({ date: '2032-01-05', startTime: start, endTime: end });
      }
      fixture.destroy();
    } finally { vi.useRealTimers(); }
  });

  it('previews inclusive dates, requires a trainer and preserves the form on conflict', () => {
    const { fixture, page, api } = setupSchedule();
    const dom = fixture.nativeElement;
    expect(dom.querySelectorAll('input[type=time]')).toHaveLength(2);
    expect(dom.querySelector('input[name=date]').type).toBe('date');
    dom.querySelector('.type-options button:last-child').click();
    page.toggleRepeat(true);
    page.toggleDay('WEDNESDAY');
    page.repeatUntil = '2032-01-12';
    expect(page.occurrenceDates).toEqual(['2032-01-05', '2032-01-07', '2032-01-12']);
    page.saveSchedule();
    expect(api.createWeeklySchedules).not.toHaveBeenCalled();
    page.form.trainerId = 3;
    page.saveSchedule();
    expect(api.createWeeklySchedules).toHaveBeenCalledWith(expect.objectContaining({
      personalTraining: true, capacity: 1, trainerId: 3, roomId: 2,
      startTime: '2032-01-05T09:00:00', endTime: '2032-01-05T10:00:00'
    }), ['MONDAY', 'WEDNESDAY'], '2032-01-12');
    expect(page.modalOpen()).toBe(true);
    fixture.detectChanges();
    expect(dom.querySelector('.schedule-error').textContent).toContain('10/01 (HLV)');
    expect(api.createSchedule).not.toHaveBeenCalled();
  });

  it('rejects inverted times and empty series and keeps a single session on one date', () => {
    const { page, api } = setupSchedule();
    page.form.startTime = '05:59';
    page.form.endTime = '06:59';
    page.saveSchedule();
    expect(page.modalErrorKey()).toBe('schedule.openHours');
    expect(api.createSchedule).not.toHaveBeenCalled();
    page.form.startTime = '09:00';
    page.form.endTime = '08:00';
    page.saveSchedule();
    expect(api.createSchedule).not.toHaveBeenCalled();
    page.form.endTime = '11:00';
    page.toggleRepeat(true);
    page.daysOfWeek = [];
    page.saveSchedule();
    expect(api.createWeeklySchedules).not.toHaveBeenCalled();
    page.toggleRepeat(false);
    page.saveSchedule();
    expect(api.createSchedule).toHaveBeenCalledWith(expect.objectContaining({
      startTime: '2032-01-05T09:00:00', endTime: '2032-01-05T11:00:00', personalTraining: false
    }));
  });

  it('keeps future contracts visible and blocks purchase before they start', () => {
    const next = { id: 2, packageId: 9, status: 'ACTIVE', validForUse: false, startDate: '2099-01-01', endDate: '2099-02-01' };
    const current = { ...next, id: 1, validForUse: true, startDate: '2020-01-01', endDate: '2098-12-31' };
    const later = { ...next, id: 3, startDate: '2099-02-02', endDate: '2099-03-01' };
    const api = {
      getPackages: () => of({ content: [{ id: 9, category: 'SELF' }] }),
      getMyMemberships: vi.fn().mockReturnValueOnce(of({ content: [later, next, current] }))
        .mockReturnValueOnce(of({ content: [later, next] })),
      getSepayStatus, getPaymentHistory: () => of({ content: [] })
    };
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    expect(page.activeMembership()?.id).toBe(1);
    expect(page.upcomingMembership()?.id).toBe(2);
    page.loadAll();
    fixture.detectChanges();
    expect(page.activeMembership()).toBeNull();
    expect(page.displayedGymPass()?.id).toBe(2);
    fixture.nativeElement.querySelector('.catalog-toggle').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.gp-pkg-card button').disabled).toBe(true);
    expect(fixture.nativeElement.querySelector('.gp-active-ms-row .gp-badge').textContent.trim())
      .toBe(page.i18n.t('membership.statusFutureRenewal'));
  });

  it('blocks legacy orders while a pass is active but still lets the member cancel the order', () => {
    const order = { id: 44, packageId: 9, status: 'PENDING', awaitingConfirmation: true };
    const api = {
      getPackages: () => of({ content: [] }),
      getMyMemberships: () => of({ content: [order, { id: 1, status: 'ACTIVE', validForUse: true }] }),
      getSepayStatus, getPaymentHistory: () => of({ content: [] }),
      confirmMembership: vi.fn(), createQrPayment: vi.fn()
    };
    TestBed.configureTestingModule({ imports: [MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    expect(fixture.nativeElement.querySelector('.order-actions .btn-primary').disabled).toBe(true);
    page.acceptOrder(page.pendingMembership()!);
    page.payMembershipQr({ ...page.pendingMembership()!, awaitingConfirmation: false });
    expect(api.confirmMembership).not.toHaveBeenCalled();
    expect(api.createQrPayment).not.toHaveBeenCalled();
    fixture.nativeElement.querySelector('.order-actions .btn-secondary').click();
    expect(page.cancelling()?.id).toBe(order.id);
  });

  it('opens the owned PT pass after payment, preferring a pass with credits over a spent one', () => {
    TestBed.configureTestingModule({ imports: [MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: { getSepayStatus } }
    ] });
    const page = TestBed.createComponent(MemberPaymentComponent).componentInstance;
    const plan = { id: 4, category: 'PT_ONLY' } as PackageDto;
    page.memberships.set([{ id: 12, packageId: 4, status: 'PENDING' } as MembershipDto]);
    expect(page.scheduleParams(plan, 'pt')).toEqual({ type: 'pt', available: true, tier: 'PT_ONLY', packageId: 4 });
    const spent = { id: 12, packageId: 4, status: 'ACTIVE', ptSessionsRemaining: 0, validForUse: true } as MembershipDto;
    page.memberships.set([spent]);
    expect(page.scheduleParams(plan, 'pt')).toEqual({ membershipId: 12, type: 'pt', available: true });
    page.memberships.set([spent, { ...spent, id: 13, ptSessionsRemaining: 2 }]);
    expect(page.scheduleParams(plan, 'pt').membershipId).toBe(13);
  });

  it('orders plans by tier and allows a standalone PT purchase after the gym pass expires', () => {
    const api = {
      getPackages: () => of({ content: [
        { id: 4, category: 'PT_ONLY', name: 'PT 1-1', durationDays: 30, ptSessionsIncluded: 5, price: 2000000 },
        { id: 3, category: 'PREMIUM', durationDays: 30, groupClasses: true, ptSessionsIncluded: 4 },
        { id: 2, category: 'STANDARD', durationDays: 30, groupClasses: true, ptSessionsIncluded: 0 },
        { id: 1, category: 'SELF', durationDays: 30, ptSessionsIncluded: 0 }
      ] }),
      getSepayStatus, getPaymentHistory: () => of({ content: [] }),
      getMyMemberships: () => of({ content: [{ id: 55, status: 'ACTIVE', validForUse: false, endDate: '2020-01-01' }] }),
      createMembership: vi.fn(() => of({ id: 75, status: 'PENDING' })),
      createQrPayment: vi.fn(() => new Subject()),
      renewMembership: vi.fn()
    };
    TestBed.configureTestingModule({ imports: [MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    expect(page.visiblePackages().map(p => p.id)).toEqual([1, 2, 3, 4]);
    page.ptOnly.set(true);
    fixture.detectChanges();
    expect(page.visiblePackages().map(p => p.id)).toEqual([3, 4]);
    const card = fixture.nativeElement.querySelectorAll('.gp-pkg-card')[1];
    expect(card.querySelectorAll('a')).toHaveLength(1);
    expect(card.querySelector('a').getAttribute('href')).toContain('tier=PT_ONLY&packageId=4');
    page.packages.update(items => items.map(item => ({ ...item })));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('.gp-pkg-card')[1]).toBe(card);
    card.querySelector('button').click();
    fixture.detectChanges();
    expect(api.createMembership).not.toHaveBeenCalled();
    fixture.nativeElement.querySelector('.gp-confirm-modal .btn-primary').click();
    expect(api.createMembership).toHaveBeenCalledWith({ packageId: 4, expectedPrice: 2000000 });
    expect(api.renewMembership).not.toHaveBeenCalled();
    expect(api.createQrPayment).toHaveBeenCalledWith({ membershipId: 75 });
  });

  it('requires PT credits for standalone coaching and clears them on switching to a gym plan', async () => {
    const api = { getPackages: () => of({ content: [] }), createPackage: vi.fn(() => new Subject()) };
    TestBed.configureTestingModule({ imports: [PackageManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: { isAdmin: () => true } }
    ] });
    const fixture = TestBed.createComponent(PackageManagementComponent);
    const page = fixture.componentInstance;
    page.openCreateModal();
    page.form.code = 'PT-TEST';
    page.form.name = 'PT 1-1';
    fixture.detectChanges();
    await fixture.whenStable();
    const select = fixture.nativeElement.querySelector('select[name=category]');
    select.value = 'PT_ONLY';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(page.includesPt).toBe(true);
    expect(fixture.nativeElement.querySelector('input[name=allowGuests]')).toBeNull();
    page.savePackage();
    expect(api.createPackage).not.toHaveBeenCalled();
    page.form.ptSessionsIncluded = 5;
    select.value = 'STANDARD';
    select.dispatchEvent(new Event('change'));
    expect(page.form.ptSessionsIncluded).toBe(0);
  });

  it('lets the server derive months only for new or changed durations', () => {
    const api = { getPackages: () => of({ content: [] }), createPackage: vi.fn(() => of({})), updatePackage: vi.fn(() => of({})) };
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api },
      { provide: AuthService, useValue: { isAdmin: () => true } }
    ] });
    const fixture = TestBed.createComponent(PackageManagementComponent);
    const page = fixture.componentInstance;
    page.openCreateModal();
    Object.assign(page.form, { code: 'GYM', name: 'Gym', durationDays: 90 });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('input[name=durationMonths]')).toBeNull();
    page.savePackage();
    expect(api.createPackage).toHaveBeenCalledWith(expect.objectContaining({
      code: 'GYM', durationDays: 90, description: undefined, originalPrice: undefined
    }));
    expect(api.createPackage).not.toHaveBeenCalledWith(expect.objectContaining({ durationMonths: expect.any(Number) }));
    expect(api.createPackage).not.toHaveBeenCalledWith(expect.objectContaining({ allowSauna: expect.any(Boolean) }));

    const legacy = { ...page.form, id: 7, durationDays: 31, durationMonths: 1 } as PackageDto;
    page.openEditModal(legacy);
    page.savePackage();
    expect(api.updatePackage).toHaveBeenCalledWith(7, expect.objectContaining({
      durationDays: 31, durationMonths: 1, description: null, originalPrice: null
    }));
    expect(api.updatePackage).not.toHaveBeenCalledWith(7, expect.objectContaining({ code: expect.any(String) }));
    expect(api.updatePackage).not.toHaveBeenCalledWith(7, expect.objectContaining({ allowSauna: expect.any(Boolean) }));
    page.openEditModal(legacy);
    page.form.durationDays = 60;
    page.savePackage();
    expect(api.updatePackage).toHaveBeenLastCalledWith(7, expect.objectContaining({ durationDays: 60, durationMonths: undefined }));
    page.openCreateModal();
    expect(page.form.code).toBe('');
    expect(page.form.durationDays).toBe(30);
  });

  it('blocks a new plan, early renewal, upgrade and standalone PT until cancellation is complete', () => {
    const plans = [
      { id: 8, category: 'STANDARD', price: 900000 },
      { id: 9, category: 'PREMIUM', price: 2500000 },
      { id: 10, category: 'PT_ONLY', ptSessionsIncluded: 1, accessibleTrainers: [{ id: 92, name: 'An', level: 'STANDARD' }] }
    ];
    const current = { id: 1, packageId: 8, status: 'ACTIVE', validForUse: true,
      accessCategory: 'STANDARD', unusedValueVnd: 600000 };
    const api = {
      getPackages: () => of({ content: plans }), getSepayStatus, getPaymentHistory: () => of({ content: [] }),
      getMyMemberships: () => of({ content: [current] }),
      createMembership: vi.fn(), renewMembership: vi.fn(), upgradeMembership: vi.fn(), createQrPayment: vi.fn()
    };
    TestBed.configureTestingModule({ imports: [MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    expect(fixture.nativeElement.textContent).toContain(page.i18n.t('memberPay.existingPlan'));
    expect(fixture.nativeElement.querySelector('.upgrade-now')).toBeNull();
    const toggle = fixture.nativeElement.querySelector('.catalog-toggle');
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(fixture.nativeElement.querySelector('.gp-pkg-card')).toBeNull();
    toggle.click();
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    const buttons = fixture.nativeElement.querySelectorAll('.gp-pkg-card button.btn-primary');
    expect(buttons).toHaveLength(3);
    const coach = fixture.nativeElement.querySelector('.coach-link');
    expect(coach.textContent).toContain('An');
    expect(coach.getAttribute('href')).toContain('trainerId=92');
    expect(coach.getAttribute('href')).toContain('packageId=10');
    for (const button of buttons) expect(button.disabled).toBe(true);
    page.review.set(page.packages()[1]);
    page.confirmPurchase();
    expect(api.createMembership).not.toHaveBeenCalled();
    expect(api.renewMembership).not.toHaveBeenCalled();
    expect(api.upgradeMembership).not.toHaveBeenCalled();
    expect(api.createQrPayment).not.toHaveBeenCalled();
    const pass = page.memberships()[0];
    page.memberships.set([{ ...pass, cancellationRequestedAt: '2026-12-01T07:00:00' }]);
    fixture.detectChanges();
    expect(buttons[2].disabled).toBe(true);
    page.memberships.set([{ ...pass, ptOnly: true, ptSessionsIncluded: 5, ptSessionsRemaining: 0 }]);
    fixture.detectChanges();
    for (const button of buttons) expect(button.disabled).toBe(true);
    page.memberships.set([{ ...pass, status: 'CANCELLED', validForUse: false }]);
    fixture.detectChanges();
    for (const button of buttons) expect(button.disabled).toBe(false);
  });

  it('keeps legacy PT credits and booking links visible while blocking another purchase', () => {
    const gymPass = { id: 1, packageName: 'Gym pass', status: 'ACTIVE', validForUse: true, endDate: '2027-05-12' };
    const ptPass = { ...gymPass, id: 2, packageName: 'PT pack', ptOnly: true,
      ptSessionsIncluded: 5, ptSessionsRemaining: 2 };
    const api = {
      getPackages: () => of({ content: [{ id: 7, category: 'SELF' },
        { id: 9, category: 'PREMIUM', name: 'Premium', ptSessionsIncluded: 1, durationDays: 30, price: 200000 }] }),
      getSepayStatus, getPaymentHistory: () => of({ content: [] }),
      getMyMemberships: () => of({ content: [ptPass, gymPass] }),
      renewMembership: vi.fn().mockReturnValue(of({ id: 33, status: 'PENDING' })),
      createQrPayment: vi.fn().mockReturnValue(new Subject())
    };
    TestBed.configureTestingModule({
      imports: [MemberPaymentComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }]
    });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    const page = fixture.componentInstance;
    page.ptOnly.set(true);
    fixture.detectChanges();
    expect(page.activeMembership()?.id).toBe(gymPass.id);
    expect(fixture.nativeElement.textContent).toContain('2/5 buổi');
    fixture.nativeElement.querySelector('.catalog-toggle').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('.gp-pkg-card')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('.gp-pkg-card a').getAttribute('href')).toBe('/portal/booking?type=pt&available=true&tier=PREMIUM&packageId=9');
    fixture.nativeElement.querySelector('.gp-pkg-card button').click();
    fixture.detectChanges();
    expect(api.renewMembership).not.toHaveBeenCalled();
    expect(api.createQrPayment).not.toHaveBeenCalled();
    expect(fixture.nativeElement.querySelector('.gp-confirm-modal')).toBeNull();
    expect(page.ptPasses()).toEqual([ptPass]);
  });

  it('does not create a QR when viewing or declining a staff proposal and asks before cancelling', () => {
    const proposal = { id: 77, status: 'PENDING', awaitingConfirmation: true, createdByName: 'Coach desk',
      packageName: 'PT test', durationDays: 30, priceAtPurchase: 12000000, createdAt: '2026-01-01T09:00:00' };
    const api = {
      getPackages: () => of({ content: [] }),
      getSepayStatus, getPaymentHistory: () => of({ content: [] }),
      getMyMemberships: vi.fn().mockReturnValue(of({ content: [proposal] })),
      confirmMembership: vi.fn(() => of({ ...proposal, awaitingConfirmation: false })),
      cancelMembership: vi.fn(() => of({ status: 'CANCELLED' })),
      createQrPayment: vi.fn().mockReturnValue(new Subject())
    };
    TestBed.configureTestingModule({ imports: [MemberPaymentComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }] });
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    fixture.detectChanges();
    const root = fixture.nativeElement;
    expect(root.querySelector('.order-summary').textContent).toContain('Coach desk');
    root.querySelector('.order-actions .btn-secondary').click();
    fixture.detectChanges();
    expect(api.cancelMembership).not.toHaveBeenCalled();
    api.getMyMemberships.mockReturnValue(of({ content: [] }));
    root.querySelector('.gp-confirm-modal .btn-danger').click();
    fixture.detectChanges();
    expect(api.cancelMembership).toHaveBeenCalledWith(77, expect.any(String));
    expect(root.querySelector('.order-summary')).toBeNull();
    expect(api.confirmMembership).not.toHaveBeenCalled();
    expect(api.createQrPayment).not.toHaveBeenCalled();
    api.getMyMemberships.mockReturnValue(of({ content: [proposal] }));
    fixture.componentInstance.loadAll();
    fixture.detectChanges();
    root.querySelector('.order-actions .btn-primary').click();
    expect(api.confirmMembership).toHaveBeenCalledExactlyOnceWith(77);
    expect(api.createQrPayment).toHaveBeenCalledExactlyOnceWith({ membershipId: 77 });
  });

  it('hides uncovered and exhausted PT sessions and shows the cost for a covered date', () => {
    const startTime = toLocalIsoDateTime(new Date(Date.now() + 86400000));
    const date = startTime.slice(0, 10);
    const slot = { id: 1, title: 'Strength', personalTraining: true, trainerName: 'Coach', startTime,
      eligibleCategories: ['DIAMOND','PT_ONLY'],
      endTime: startTime, availableSpots: 1, capacity: 1 };
    const api = {
      getSchedules: () => of({ page: 0, totalPages: 1, content: [slot, { ...slot, id: 2, personalTraining: false }] }),
      getMyMemberships: () => of({ content: [{ id: 9, status: 'ACTIVE', startDate: date, endDate: date, ptSessionsRemaining: 1 }] })
    };
    TestBed.configureTestingModule({
      imports: [MemberBookingComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }]
    });
    const fixture = TestBed.createComponent(MemberBookingComponent);
    const page = fixture.componentInstance;
    page.typeFilter.set('pt');
    fixture.detectChanges();
    expect(page.filteredSchedules()).toHaveLength(1);
    expect(page.creditsOn(startTime)).toBe(1);
    expect(page.creditsOn('2001-01-01')).toBe(0);
    fixture.nativeElement.querySelector('.gp-class-card button').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.gp-modal').textContent).toContain(page.i18n.t('schedule.ptCost'));
    page.closeConfirm();
    page.memberships.set([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.gp-class-card')).toBeNull();
    expect(page.emptyMessage()).toBe('access.noActivePass');
    const lesson = page.schedules()[0];
    page.memberships.set([{ startDate: date, endDate: date, ptSessionsIncluded: 3, ptSessionsRemaining: 0 } as MembershipDto]);
    expect(page.filteredSchedules()).toEqual([]);
    expect(page.emptyMessage()).toBe('schedule.ptExhausted');
    page.memberships.set([{ ptSessionsRemaining: 1, startDate: '2001-01-01', endDate: '2001-01-31' } as MembershipDto]);
    expect(page.filteredSchedules()).toEqual([]);
    expect(page.restriction({ ...lesson, availableSpots: 0 })).toBe('schedule.ptFull');
  });

  it('paginates eligible sessions, resets the page and keeps the selected trainer filter', () => {
    const startTime = toLocalIsoDateTime(new Date(Date.now() + 86400000));
    const date = startTime.slice(0, 10);
    const pass = { id: 12, packageId: 20, status: 'ACTIVE', packageName: 'PT 10', startDate: date,
      endDate: date, accessCategory: 'PT_ONLY', ptOnly: true, ptSessionsRemaining: 7, ptSessionsIncluded: 10 };
    const slots = Array.from({ length: 11 }, (_, id) => ({ id, title: 'Session ' + id,
      startTime, endTime: startTime, availableSpots: 1, personalTraining: true, ptBookingReady: true,
      eligibleCategories: ['PT_ONLY'], ptPackageIds: [20] }));
    const api = {
      getMyMemberships: () => of({ content: [pass] }),
      getSchedules: vi.fn(() => of({ content: slots }))
    };
    TestBed.configureTestingModule({ imports: [MemberBookingComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api },
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap({ trainerId: '92' }) } } }
    ] });
    const fixture = TestBed.createComponent(MemberBookingComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    expect(api.getSchedules).toHaveBeenCalledWith(expect.objectContaining({ trainerId: 92, packageId: 20 }));
    expect(fixture.nativeElement.querySelector('.pass-choice').textContent).toContain('7/10');
    expect(fixture.nativeElement.querySelector('app-pagination')).toBeTruthy();
    expect(page.visibleSlots()).toHaveLength(9);
    page.requestedPage.set(1);
    expect(page.visibleSlots().map(s => s.id)).toEqual([9, 10]);
    page.schedules.set(page.schedules().slice(0, 4));
    expect(page.page()).toBe(0);
    expect(page.visibleSlots()).toHaveLength(4);
    page.selectDate(date);
    expect(page.requestedPage()).toBe(0);
  });

  it('matches each slot to an active contract and submits the contract selected by the member', () => {
    const startTime = toLocalIsoDateTime(new Date(Date.now() + 86400000));
    const date = startTime.slice(0, 10);
    const group = { id: 1, title: 'Yoga', startTime, endTime: startTime, personalTraining: false,
      availableSpots: 1, eligibleCategories: ['STANDARD'] };
    const pt = { ...group, id: 2, title: 'PT', personalTraining: true, ptBookingReady: true,
      eligibleCategories: ['PT_ONLY'], ptPackageIds: [20] };
    const pass = { id: 11, packageName: 'Yoga 30', packageId: 10, status: 'ACTIVE', startDate: date, endDate: date,
      groupClasses: true, accessCategory: 'STANDARD' };
    const api = {
      getMyMemberships: () => of({ content: [pass,
        { ...pass, id: 12, packageId: 20, groupClasses: false, ptOnly: true, accessCategory: 'PT_ONLY', ptSessionsRemaining: 1 },
        { ...pass, id: 13, status: 'PENDING', accessCategory: 'VIP' }] }),
      getSchedules: () => of({ content: [group, pt, { ...group, id: 3, eligibleCategories: ['VIP'] },
        { ...pt, id: 4, ptPackageIds: [30] }, { ...pt, id: 5, ptBookingReady: false },
        { ...group, id: 6, startTime: toLocalIsoDateTime(new Date(Date.now() + 2 * 86400000)) }] }),
      createBooking: vi.fn(() => of({ createdAt: '2026-12-27T08:45:17' }))
    };
    TestBed.configureTestingModule({ imports: [MemberBookingComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }] });
    const fixture = TestBed.createComponent(MemberBookingComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    expect(page.filteredSchedules().map(s => s.id)).toEqual([1, 2]);
    const toggle = fixture.nativeElement.querySelector('.advanced-toggle');
    expect(fixture.nativeElement.querySelectorAll('.pass-choice')).toHaveLength(2);
    expect(fixture.nativeElement.querySelector('.pass-choice').textContent).toContain('Yoga 30');
    toggle.click();
    fixture.detectChanges();
    fixture.nativeElement.querySelector('.pass-choice').click();
    expect(page.selectedMembershipId()).toBe(11);
    toggle.click();
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(page.filteredSchedules().map(s => s.id)).toEqual([1]);
    page.openConfirm(page.schedules()[1]);
    expect(page.confirmTarget()).toBeNull();
    page.selectedMembershipId.set(12);
    expect(page.filteredSchedules().map(s => s.id)).toEqual([2]);
    page.openConfirm(page.filteredSchedules()[0]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.gp-confirm-summary').textContent).toContain(page.i18n.t('booking.bookingTime'));
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');
    page.submitBooking();
    expect(api.createBooking).toHaveBeenCalledWith(expect.objectContaining({ membershipId: 12, scheduleId: 2 }));
    expect(success).toHaveBeenCalledWith(page.i18n.t('booking.toastCreated'),
      expect.stringContaining(page.i18n.formatDateTime('2026-12-27T08:45:17')));
  });

  it('does not request schedules for a self-training pass without class or PT access', () => {
    const api = { getSchedules: vi.fn(), getMyMemberships: () => of({ content: [{
      id: 1, status: 'ACTIVE', startDate: '2001-01-01', endDate: '2099-01-01', groupClasses: false, ptSessionsRemaining: 0
    }] }) };
    TestBed.configureTestingModule({ imports: [MemberBookingComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }] });
    const fixture = TestBed.createComponent(MemberBookingComponent);
    fixture.detectChanges();
    expect(api.getSchedules).not.toHaveBeenCalled();
    expect(fixture.componentInstance.filteredSchedules()).toEqual([]);
  });

  it('closes the confirmation immediately if the last seat disappears in another session', () => {
    const startTime = toLocalIsoDateTime(new Date(Date.now() + 86400000));
    const slot = { id: 9, title: 'PT', startTime, endTime: startTime, personalTraining: true, availableSpots: 1 };
    const getSchedules = vi.fn(() => of({ content: [slot], page: 0, totalPages: 1 }));
    const api = { getSchedules, getMyMemberships: () => of({ content: [{
      id: 77, status: 'ACTIVE', startDate: startTime.slice(0, 10), endDate: startTime.slice(0, 10), ptSessionsRemaining: 1
    }] }) };
    TestBed.configureTestingModule({ imports: [MemberBookingComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }] });
    const fixture = TestBed.createComponent(MemberBookingComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    page.openConfirm(page.schedules()[0]);
    expect(page.confirmTarget()?.id).toBe(9);
    getSchedules.mockReturnValue(of({ content: [{ ...slot, availableSpots: 0 }], page: 0, totalPages: 1 }));
    window.dispatchEvent(new Event('gym-change'));
    expect(page.confirmTarget()).toBeNull();
    expect(page.schedules()[0].availableSpots).toBe(0);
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
        { provide: GymApiService, useValue: { getSchedules, getMyMemberships: () => of({ content: [{ id: 11, status: 'ACTIVE', groupClasses: true, accessCategory:'SILVER', startDate:'2020-01-01', endDate:'2099-12-31' }], page: 0, totalPages: 1 }) } }
      ]
    });
    return TestBed.createComponent(MemberBookingComponent);
  }

  it('waits for a full class without booking it and honors frozen dates', () => {
    const api = { joinWaitlist: vi.fn(() => of({})), leaveWaitlist: vi.fn(() => of({})), createBooking: vi.fn() };
    TestBed.configureTestingModule({ imports: [MemberBookingComponent], providers: [
      provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api }
    ] });
    const page = TestBed.createComponent(MemberBookingComponent).componentInstance;
    const slot = { id: 24, startTime: '2030-05-01T09:00', availableSpots: 0, personalTraining: false } as ScheduleDto;
    const pass = { id: 8, groupClasses: true, startDate:'2030-04-01', endDate:'2030-06-01' } as MembershipDto;
    page.memberships.set([{ ...pass, frozenUntil: '2030-05-01' }]);
    page.toggleWaitlist(slot);
    expect(api.joinWaitlist).not.toHaveBeenCalled();
    page.memberships.set([{ ...pass, frozenUntil: '2030-04-30' }]);
    page.toggleWaitlist(slot);
    expect(api.joinWaitlist).toHaveBeenCalledExactlyOnceWith(24, 8);
    expect(page.waitlist()).toEqual([24]);
    page.toggleWaitlist(slot);
    expect(api.leaveWaitlist).toHaveBeenCalledExactlyOnceWith(24);
    expect(page.waitlist()).toEqual([]);
    expect(api.createBooking).not.toHaveBeenCalled();
  });

  it('checks the room and trainer tier on the class date before opening the booking dialog', () => {
    const page = setupBooking(() => of({ content: [], page: 0, totalPages: 0 })).componentInstance;
    expect(page.packageId).toBeNull();
    const slot = { id: 24, startTime: '2030-05-01T09:00', availableSpots: 1,
      eligibleCategories: ['GOLD','DIAMOND'] } as ScheduleDto;
    const pass = { groupClasses: true, startDate:'2030-05-01', endDate:'2030-05-01', ptSessionsRemaining:1 } as MembershipDto;
    page.memberships.set([{ ...pass, accessCategory:'SELF' }]);
    page.openConfirm(slot);
    expect(page.confirmTarget()).toBeNull();
    expect(page.restriction(slot)).toBe('access.upgrade');
    page.memberships.set([{ ...pass, accessCategory:'BASIC' }]);
    expect(page.restriction({ ...slot, personalTraining:true })).toBe('access.upgrade');
    page.memberships.set([{ ...pass, accessCategory:'GOLD' }]);
    expect(page.restriction(slot)).toBeNull();
    expect(page.creditsOn(slot.startTime, slot)).toBe(1);
    expect(page.creditsOn('2030-05-02', slot)).toBe(0);
    expect(page.passFor(slot)?.accessCategory).toBe('GOLD');
    const pt = { ...slot, personalTraining: true, ptPackageIds: [2] };
    page.memberships.set([{ ...pass, accessCategory: 'GOLD', packageId: 1 }]);
    expect(page.restriction(pt)).toBe('access.upgrade');
    expect(page.passFor(pt)).toBeUndefined();
    page.memberships.set([{ ...pass, accessCategory: 'GOLD', packageId: 2 }]);
    expect(page.restriction(pt)).toBeNull();
    expect(page.passFor({ ...pt, ptPackageIds: [] })).toBeUndefined();
  });

  it('includes distant dates and refreshes member availability while preserving the date selection', () => {
    vi.useFakeTimers();
    try {
      const lesson = { id: 13, title: 'PT session', startTime: '2038-02-01T08:00:00', endTime: '2038-02-01T09:00:00' };
      const getSchedules = vi.fn(() => of({ content: [lesson], page: 0, totalPages: 1 }));
      const fixture = setupBooking(getSchedules);
      fixture.detectChanges();
      const page = fixture.componentInstance;
      expect(page.allUpcoming()).toBe(true);
      expect(getSchedules).toHaveBeenLastCalledWith(expect.objectContaining({ toTime: undefined }));
      expect(page.filteredSchedules()).toEqual([lesson]);
      page.selectDate('2038-02-01');
      expect(getSchedules).toHaveBeenLastCalledWith(expect.objectContaining({
        fromTime: '2038-02-01T00:00:00', toTime: '2038-02-02T00:00:00'
      }));
      getSchedules.mockReturnValue(of({ content: [], page: 0, totalPages: 0 }));
      vi.advanceTimersByTime(15000);
      expect(page.filteredSchedules()).toEqual([]);
      expect(page.selectedDate()).toBe('2038-02-01');
      fixture.destroy();
      const calls = getSchedules.mock.calls.length;
      vi.advanceTimersByTime(15000);
      expect(getSchedules).toHaveBeenCalledTimes(calls);
    } finally { vi.useRealTimers(); }
  });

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

  it('refreshes the calendar on return and shows the end date for a class crossing days', () => {
    const startTime = toLocalIsoDateTime(new Date(Date.now() + 86400000));
    const endTime = toLocalIsoDateTime(new Date(Date.now() + 30 * 86400000));
    const lesson = { id: 79, title: 'Group-X', startTime, endTime, availableSpots: 10, capacity: 10 };
    const getSchedules = vi.fn().mockReturnValueOnce(of({ page: 0, totalPages: 0, content: [] }))
      .mockReturnValue(of({ page: 0, totalPages: 1, content: [lesson] }));
    const fixture = setupBooking(getSchedules);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    expect(page.filteredSchedules()).toHaveLength(0);
    window.dispatchEvent(new Event('focus'));
    fixture.detectChanges();
    expect(page.filteredSchedules()).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('.gp-class-card').textContent).toContain(page.i18n.formatDate(endTime));
    page.openConfirm(page.filteredSchedules()[0]);
    window.dispatchEvent(new Event('focus'));
    fixture.detectChanges();
    expect(getSchedules).toHaveBeenCalledTimes(2);
    expect(fixture.nativeElement.querySelector('.gp-modal').textContent).toContain(page.i18n.formatDate(endTime));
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

    comp.selectDate('');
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
    expect(page.querySelector('.gp-day-pills')).toBeNull();
    page.querySelector<HTMLButtonElement>('.advanced-toggle')!.click();
    fixture.detectChanges();
    expect(page.querySelectorAll('.pass-choice')).toHaveLength(1);
    expect(page.querySelector('.purchased-passes .btn')).toBeNull();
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

describe('Manual account passwords', () => {
  function accounts(admin: boolean) {
    const users = [
      { id: 1, email: 'admin@example.com', fullName: 'Admin', role: 'ADMIN', status: 'ACTIVE' },
      { id: 2, email: 'trainer@example.com', fullName: 'Trainer', role: 'TRAINER', status: 'ACTIVE' },
      { id: 3, email: 'staff@example.com', fullName: 'Staff', role: 'EMPLOYEE', status: 'LOCKED' }
    ];
    const auth = {
      isAdmin: () => admin,
      currentUser: () => admin ? users[0] : { ...users[2], status: 'ACTIVE' },
      changePassword: vi.fn(() => of(undefined)),
      setUserPassword: vi.fn(() => of(undefined))
    };
    const api = {
      getUsers: vi.fn(() => of({ content: users, totalElements: users.length, totalPages: 1 })),
      updateUser: vi.fn(() => of({}))
    };
    TestBed.configureTestingModule({ imports: [AccountManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: AuthService, useValue: auth },
      { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(AccountManagementComponent);
    fixture.detectChanges();
    return { fixture, page: fixture.componentInstance, auth, api };
  }

  it('lets an admin maintain the check-in photo on member accounts', async () => {
    const { fixture, page, api } = accounts(true);
    const current = { ...page.users()[1], role: 'MEMBER' as const, avatarUrl: '/old.jpg' };
    page.openEditModal(current);
    fixture.detectChanges();
    await fixture.whenStable();
    const field = fixture.nativeElement.querySelector('input[name=avatarUrl]');
    expect(field.value).toBe('/old.jpg');
    field.value = ' /photos/an.jpg ';
    field.dispatchEvent(new Event('input'));
    page.saveUser();
    expect(api.updateUser).toHaveBeenCalledExactlyOnceWith(current.id, expect.objectContaining({ avatarUrl: '/photos/an.jpg' }));
  });

  it('saves name and role with one request and preserves the avatar', () => {
    const { page, api } = accounts(true);
    const current = { ...page.users()[1], avatarUrl: '/coach.png' };
    page.openEditModal(current);
    page.userForm.fullName = 'New name';
    page.userForm.role = 'EMPLOYEE';
    page.saveUser();
    expect(api.updateUser).toHaveBeenCalledExactlyOnceWith(current.id, {
      fullName: 'New name', phone: null, avatarUrl: '/coach.png', role: 'EMPLOYEE'
    });
  });

  it('only sets the selected active non-admin password after confirmation and clears the form', () => {
    const { page, fixture, auth } = accounts(true);
    const rows = fixture.nativeElement.querySelectorAll('tbody tr');
    const label = TestBed.inject(I18nService).t('user.setPassword');
    expect(rows[0].textContent).not.toContain(label);
    expect(rows[2].textContent).not.toContain(label);
    const action = Array.from<HTMLButtonElement>(rows[1].querySelectorAll('button'))
      .find(btn => btn.textContent?.trim() === label);
    action!.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('input[name=currentPassword]')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('trainer@example.com');
    page.pwdForm.newPassword = 'chosenPass';
    page.pwdForm.confirmPassword = 'different';
    page.submitChangePassword();
    expect(auth.setUserPassword).not.toHaveBeenCalled();
    page.pwdForm.confirmPassword = 'chosenPass';
    page.submitChangePassword();
    expect(auth.setUserPassword).toHaveBeenCalledWith(2, 'chosenPass');
    expect(auth.changePassword).not.toHaveBeenCalled();
    expect(page.pwdForm.newPassword).toBe('');
    expect(page.passwordTarget()).toBeNull();
    expect(page.activeTab()).toBe('users');
  });

  it('lets employees change only their own password without fetching other accounts', () => {
    const { page, fixture, auth, api } = accounts(false);
    expect(fixture.nativeElement.querySelector('input[name=currentPassword]')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('table')).toBeNull();
    page.switchTab('users');
    expect(page.activeTab()).toBe('security');
    page.pwdForm = { currentPassword: '', newPassword: 'chosenPass', confirmPassword: 'chosenPass' };
    page.submitChangePassword();
    expect(auth.changePassword).not.toHaveBeenCalled();
    page.pwdForm.currentPassword = 'currentPass';
    page.submitChangePassword();
    expect(auth.changePassword).toHaveBeenCalledWith('currentPass', 'chosenPass');
    expect(auth.setUserPassword).not.toHaveBeenCalled();
    expect(api.getUsers).not.toHaveBeenCalled();
  });

  it('clears the selected account and password on cancel before the admin changes their own', () => {
    const { page, auth } = accounts(true);
    page.switchTab('security', page.users()[1]);
    page.pwdForm.newPassword = 'notSubmitted';
    page.switchTab('users');
    page.switchTab('security');
    expect(page.pwdForm.newPassword).toBe('');
    page.pwdForm = { currentPassword: 'oldAdmin', newPassword: 'newAdmin', confirmPassword: 'newAdmin' };
    page.submitChangePassword();
    expect(auth.changePassword).toHaveBeenCalledWith('oldAdmin', 'newAdmin');
    expect(auth.setUserPassword).not.toHaveBeenCalled();
  });
});

describe('ERR-15: Password validation consistency in Member and Staff creation vs update', () => {
  it('requires password >= 6 chars on creation but allows updating without password', async () => {
    const createMember = vi.fn(() => of({}));
    const updateMember = vi.fn(() => of({}));
    const createEmployee = vi.fn(() => of({}));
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
            createMember,
            updateMember,
            getUsers: () => of({ page: 0, totalPages: 1, last: true, content: [
              { id: 83, fullName: 'Lễ tân', email: 'desk@example.com', profileLinked: false },
              { id: 84, fullName: 'Đã liên kết', email: 'linked@example.com', profileLinked: true }
            ] }),
            createEmployee,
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
    expect(createMember).not.toHaveBeenCalled();

    memberComp.memberForm.password = '123456'; // valid >= 6 chars
    memberComp.saveMember();
    expect(createMember).toHaveBeenCalledWith(expect.objectContaining({
      email: 'hv@gympro.vn', password: '123456', phone: undefined, gender: undefined, heightCm: undefined
    }));
    expect(memberComp.assignModalOpen()).toBe(false);
    expect(memberComp.qrModalOpen()).toBe(false);

    // Updating existing member does not require password
    memberComp.editingMember.set({ id: 10, fullName: 'HV Cũ', email: 'hv@gympro.vn' } as any);
    memberComp.memberForm.password = '';
    memberComp.saveMember();
    expect(updateMember).toHaveBeenCalledWith(10, {
      fullName: 'Hội viên Mới', phone: null, gender: null, dateOfBirth: null,
      address: null, heightCm: null, weightKg: null, notes: null
    });
    memberComp.openCreateModal();
    expect(memberComp.memberForm.fullName).toBe('');
    expect(memberComp.memberForm.email).toBe('');

    const staffComp = TestBed.createComponent(StaffManagementComponent).componentInstance;
    staffComp.openCreateModal();
    staffComp.form.fullName = 'Nhân viên Mới';
    staffComp.form.email = 'nv@gympro.vn';
    staffComp.form.password = ''; // empty
    staffComp.saveEmployee();
    expect(createEmployee).not.toHaveBeenCalled();

    staffComp.form.password = 'Staff@123';
    staffComp.saveEmployee();
    expect(createEmployee).toHaveBeenCalledWith(expect.objectContaining({ password: 'Staff@123', userId: undefined }));

    staffComp.openCreateModal();
    expect(staffComp.unlinkedAccounts().map(u => u.id)).toEqual([83]);
    staffComp.selectAccount(83);
    staffComp.saveEmployee();
    expect(createEmployee).toHaveBeenCalledTimes(2);
    expect(createEmployee).toHaveBeenLastCalledWith(expect.objectContaining({ userId: 83, password: undefined }));
    staffComp.openCreateModal();
    expect(staffComp.accountId).toBeNull();

    // Updating existing employee does not require password
    staffComp.openEditModal({ id: 20, fullName: 'NV Cũ', email: 'nv@gympro.vn' } as any);
    staffComp.form.password = '';
    staffComp.saveEmployee();
    expect(updateEmployeeCalled).toBe(true);
  });
});

describe('Blue Ocean SaaS Dashboard & Navigation', () => {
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

  it('shows all outstanding cancellation requests even when the current page does not include them', () => {
    const pass = buildMembership({ cancellationRequestedAt: '2026-12-06T09:10:00', endDate: '2099-12-31' });
    const getMemberships = vi.fn((params: { cancellationRequested?: boolean }) => of(
      params.cancellationRequested ? { content: [pass], totalElements: 1, totalPages: 1 }
        : { content: [buildMembership({ id: 15 })], totalElements: 31, totalPages: 4 }));
    TestBed.configureTestingModule({ imports: [MembershipManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: { getMemberships } },
      { provide: AuthService, useValue: { isAdmin: () => true } }
    ] });
    const fixture = TestBed.createComponent(MembershipManagementComponent);
    const page = fixture.componentInstance;
    page.page.set(2);
    page.keyword = 'unrelated';
    fixture.detectChanges();
    const button = fixture.nativeElement.querySelector('button[aria-pressed]');
    expect(button.textContent).toContain('1');
    expect(page.items()[0].id).toBe(15);
    button.click();
    fixture.detectChanges();
    expect(page.keyword).toBe('');
    expect(page.page()).toBe(0);
    expect(page.items()[0].id).toBe(pass.id);
    expect(getMemberships).toHaveBeenCalledTimes(3);
    expect(fixture.nativeElement.querySelector('tbody').textContent)
      .toContain(page.i18n.formatDateTime(pass.cancellationRequestedAt!));
    button.click();
    expect(page.statusFilter).toBe('');
  });

  it('allows only admins to approve cancellation and preserves the receipt', () => {
    const admin = signal(false);
    const pass = buildMembership({ endDate: '2099-12-31',
      cancellationRequestedAt: '2026-12-05T12:00:00' });
    const api = {
      getMemberships: vi.fn(() => of({content: [pass], totalElements: 1, totalPages: 1})),
      cancelMembership: vi.fn(() => of({}))
    };
    TestBed.configureTestingModule({imports: [MembershipManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), {provide: GymApiService, useValue: api},
      {provide: AuthService, useValue: {isAdmin: admin}}
    ]});
    const fixture = TestBed.createComponent(MembershipManagementComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    expect(page.canCancel(pass)).toBe(false);
    admin.set(true);
    fixture.detectChanges();
    expect(page.canCancel(pass)).toBe(true);
    expect(page.canCancel({...pass, refundStatus: 'REFUND_PENDING'})).toBe(false);
    expect(page.canFreeze({...pass, durationDays: 90})).toBe(false);
    expect(page.canFreeze({...pass, cancellationRequestedAt: null, durationDays: 90, validForUse: true})).toBe(true);
    expect(page.canFreeze({...pass, cancellationRequestedAt: null, durationDays: 89})).toBe(false);
    expect(page.canFreeze({...pass, cancellationRequestedAt: null, durationDays: 90, frozenUntil: '2020-01-01'})).toBe(false);
    page.statusFilter = 'CANCELLATION_REQUESTED';
    page.search();
    expect(api.getMemberships).toHaveBeenCalledWith(expect.objectContaining({cancellationRequested: true}));
    page.page.set(1);
    page.askCancel(pass);
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector('.gp-confirm-modal');
    expect(dialog.textContent).toContain('Giữ nguyên khoản đã thu');
    page.confirmCancel('Test');
    expect(api.cancelMembership).toHaveBeenCalledExactlyOnceWith(1, 'Test');
    expect(api.getMemberships).toHaveBeenLastCalledWith(expect.objectContaining({cancellationRequested: true, page: 0}));
  });

  it.each([false, true])('lets a member request cancellation separately from unpaid orders (frozen = %s)', frozen => {
    const pass = buildMembership(frozen
      ? {validForUse: false, startDate: '2025-01-01', endDate: '2099-12-31', frozenUntil: '2099-01-30'}
      : {});
    const api = {
      getPackages: () => of({content: []}), getSepayStatus, getPaymentHistory: () => of({content: []}),
      getMyMemberships: () => of({content: [pass]}), requestCancellation: vi.fn(() => of({})),
      cancelMembership: vi.fn()
    };
    TestBed.configureTestingModule({imports: [MemberPaymentComponent], providers: [
      provideHttpClient(), provideRouter([]), {provide: GymApiService, useValue: api}
    ]});
    const fixture = TestBed.createComponent(MemberPaymentComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    if (frozen) {
      expect(page.hasUnexpiredPass()).toBe(true);
      expect(page.paymentBlocked()).toBe(true);
      expect(page.i18n.membershipStatus(pass)).toContain(page.i18n.t('memberPay.frozenUntil'));
      expect(fixture.nativeElement.textContent).toContain(page.i18n.membershipStatus(pass));
      expect(page.i18n.membershipStatus(pass, '2099-01-31')).toBe(page.i18n.t('membership.statusActive'));
    }
    const request = fixture.nativeElement.querySelector(frozen ? '.gp-alert-info .btn-sm' : '.gp-active-ms-row .btn-sm');
    expect(request).not.toBeNull();
    request.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.gp-confirm-modal').textContent)
      .toContain('không được hoàn lại');
    page.requestCancellation(' ');
    expect(api.requestCancellation).not.toHaveBeenCalled();
    page.requestCancellation('Đổi lịch');
    expect(api.requestCancellation).toHaveBeenCalledExactlyOnceWith(1, 'Đổi lịch');
    expect(api.cancelMembership).not.toHaveBeenCalled();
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
    const today = probe.i18n.todayIsoDate();
    expect(probe.i18n.todayIsoDate(new Date('2026-12-31T17:00:00Z'))).toBe('2027-01-01');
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
    expect(comp.canCancel(currentActive, today)).toBe(false);

    expect(comp.statusLabel(futureActive, today)).toBe('Gia hạn (Chờ hiệu lực)');
    expect(comp.statusBadgeClass(futureActive, today)).toBe('gp-badge-info');
    expect(comp.canCancel(futureActive, today)).toBe(false);

    expect(comp.statusLabel(overdueActive, today)).toBe('Hết hạn');
    expect(comp.statusBadgeClass(overdueActive, today)).toBe('gp-badge-neutral');
    expect(comp.canCancel(overdueActive, today)).toBe(false);

    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr'));
    expect(rows.length).toBe(3);

    expect(rows[0].textContent).toContain('Đang hiệu lực');
    for (const row of rows.slice(0, 2)) {
      expect(Array.from(row.querySelectorAll('button')).some(btn => btn.textContent.includes('Gia hạn'))).toBe(false);
    }
    comp.openRenewModal(currentActive);
    expect(comp.modalOpen()).toBe(false);
    expect(rows[0].textContent).not.toContain('Hủy gói');

    expect(rows[1].textContent).toContain('Gia hạn (Chờ hiệu lực)');
    expect(rows[1].textContent).not.toContain('Hủy gói');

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
            getSepayStatus, getPaymentHistory: () => of({ content: [polledPayment], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true }),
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
    const qr = modalEl.querySelector('.gp-modal img');
    expect(qr?.getAttribute('src')).toBe(polledPayment.qrImageUrl);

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
  const preview = { memberId: 10, memberCode: 'APX-1001', memberName: 'Nguyễn Minh Tâm', avatarUrl: '/photos/an.jpg' };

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

  it('cannot confirm an ongoing PT booking as self-training', () => {
    const visit = { id: 8, bookingId: 26, openPtBooking: true, memberName: 'An', status: 'CHECKED_IN',
      checkInTime: '2026-12-29T07:00:00', pendingPtSessions: [] };
    const api = {
      getCheckInHistory: () => of({ content: [visit], totalElements: 1, totalPages: 1 }),
      checkOut: vi.fn(() => of({ ...visit, status: 'CHECKED_OUT' }))
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    const root = fixture.nativeElement;
    expect(root.querySelector('tbody .btn-primary')).toBeNull();
    expect(root.querySelector('tbody button').textContent).toContain(fixture.componentInstance.i18n.t('checkin.exitOnly'));
    root.querySelector('tbody button').click();
    fixture.detectChanges();
    root.querySelector('[role=dialog] .btn-primary').click();
    expect(api.checkOut).toHaveBeenCalledExactlyOnceWith(8, undefined, true);
  });

  it.each([true, false])('keeps PT checkout and staff settlement separate (reported before exit: %s)', reported => {
    const pt = { bookingId: 26, title: 'PT morning', startTime: '2026-12-29T08:00', endTime: '2026-12-29T09:00',
      report: reported ? 'COMPLETED' : null };
    const visit = { id: 8, bookingId: 26, memberCode: 'HV1', memberName: 'An', status: 'CHECKED_IN',
      checkInTime: '2026-12-29T07:00:00', workoutConfirmedAt: '', checkOutTime: '', pendingPtSessions: [pt] };
    const api = {
      getCheckInHistory: () => of({ content: [{ ...visit }], totalElements: 1, totalPages: 1 }),
      checkOut: vi.fn(() => {
        visit.status = 'CHECKED_OUT';
        visit.checkOutTime = '2026-12-29T09:10:00';
        return of({ ...visit });
      }),
      confirmPt: vi.fn(() => {
        visit.workoutConfirmedAt = '2026-12-29T09:11:00';
        visit.pendingPtSessions = [];
        return of({});
      })
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    const page = fixture.componentInstance;
    const row = () => fixture.nativeElement.querySelector('tbody tr');
    fixture.detectChanges();
    expect(row().querySelector('button').textContent).toContain(page.i18n.t('checkin.checkoutBtn'));
    page.confirmPt(page.history()[0], 26);
    expect(api.confirmPt).not.toHaveBeenCalled();
    row().querySelector('button').click();
    fixture.detectChanges();
    expect(api.checkOut).toHaveBeenCalledExactlyOnceWith(8);
    expect(api.confirmPt).not.toHaveBeenCalled();
    if (!reported) {
      expect(row().querySelector('button')).toBeNull();
      expect(row().textContent).toContain(page.i18n.t('checkin.waitTrainer'));
      pt.report = 'COMPLETED';
      window.dispatchEvent(new Event('gym-change'));
      fixture.detectChanges();
    }
    expect(row().textContent).toContain('PT morning');
    expect(row().querySelector('button').textContent).toContain(page.i18n.t('checkin.confirmPt'));
    row().querySelector('button').click();
    fixture.detectChanges();
    expect(api.confirmPt).toHaveBeenCalledExactlyOnceWith(26);
    expect(row().textContent).toContain(page.i18n.t('checkin.successful'));
    expect(row().querySelector('button')).toBeNull();
  });

  it('confirms only the chosen workout, then records success at checkout', () => {
    const visit = { id: 8, memberCode: 'HV1', memberName: 'An', status: 'CHECKED_IN',
      checkInTime: '2026-12-29T07:00:00', workoutConfirmedAt: '', checkOutTime: '' };
    const api = {
      getCheckInHistory: () => of({ content: [{ ...visit }], totalElements: 1, totalPages: 1 }),
      workoutSessions: vi.fn(() => of([{ id: 32, title: 'Yoga', startTime: '2026-12-29T08:00', endTime: '2026-12-29T09:00' }])),
      confirmWorkout: vi.fn(() => {
        visit.workoutConfirmedAt = '2026-12-29T09:05:00';
        return of({ ...visit });
      }),
      checkOut: vi.fn(() => {
        visit.status = 'CHECKED_OUT';
        visit.checkOutTime = '2026-12-29T09:10:00';
        return of({ ...visit });
      })
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    const root = fixture.nativeElement;
    root.querySelector('tbody button.btn-primary').click();
    fixture.detectChanges();
    root.querySelector('[role=dialog] input').click();
    fixture.detectChanges();
    root.querySelector('[role=dialog] .btn-primary').click();
    fixture.detectChanges();
    expect(api.confirmWorkout).toHaveBeenCalledWith(8, [32]);
    expect(api.checkOut).not.toHaveBeenCalled();
    expect(root.querySelector('tbody').textContent).toContain(fixture.componentInstance.i18n.t('checkin.waitCheckout'));
    root.querySelector('tbody button.btn-primary').click();
    fixture.detectChanges();
    expect(api.checkOut).toHaveBeenCalledWith(8);
    expect(root.querySelector('tbody').textContent).toContain(fixture.componentInstance.i18n.t('checkin.successful'));
    expect(root.querySelector('tbody button')).toBeNull();
  });

  it('requires an actual exit time for a previously confirmed, automatically closed visit', () => {
    const visit = { id: 8, memberCode: 'HV1', memberName: 'An', status: 'AUTO_CLOSED',
      checkInTime: '2026-12-29T07:00:00', workoutConfirmedAt: '2026-12-29T09:00:00' };
    const api = {
      getCheckInHistory: () => of({ content: [visit, { ...visit, id: 9, workoutConfirmedAt: null }] }),
      checkOut: vi.fn(() => of({ ...visit, status: 'CHECKED_OUT' }))
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    const root = fixture.nativeElement;
    expect(root.querySelectorAll('tbody button')).toHaveLength(1);
    expect(root.querySelector('tbody').textContent).toContain('Tự đóng do thiếu check-out');
    root.querySelector('tbody button').click();
    fixture.detectChanges();
    const submit = root.querySelector('[role=dialog] button.btn-primary');
    expect(submit.disabled).toBe(true);
    const time = root.querySelector('[role=dialog] input[type=time]');
    time.value = '09:15';
    time.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    submit.click();
    expect(api.checkOut).toHaveBeenCalledExactlyOnceWith(8, '09:15');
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
            previewManualCheckIn: () => of(preview),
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

    const canvas = vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
      drawImage: vi.fn(), getImageData: vi.fn()
    } as unknown as CanvasRenderingContext2D);
    try {
      await comp.startCamera();
      expect(canvas).toHaveBeenCalledWith('2d', { willReadFrequently: true });
    } finally { canvas.mockRestore(); }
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
    expect(comp.handleDetectedQrValue('', t0 + 500)).toBe(false);
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 1500)).toBe(false); // cooldown after removal
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 4500)).toBe(true);
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 9000)).toBe(false); // still held in view
    expect(scannedPayloads.length).toBe(2);

    // Tắt camera -> dừng MediaStreamTrack và dùng nhập mã thủ công dự phòng
    comp.stopCamera(true);
    expect(comp.cameraActive()).toBe(false);
    expect(trackStopped).toBe(true);

    comp.scanCode = 'APX-1001';
    comp.submitScan();
    expect(scannedPayloads.length).toBe(2);
    comp.identityChecked = true;
    comp.confirmManual();
    expect(scannedPayloads.length).toBe(3);
    expect(scannedPayloads[2]).toEqual({ code: 'APX-1001', method: 'MANUAL', verifiedMemberId: 10 });
    expect(comp.lastResult()?.allowed).toBe(true);
    comp.scanCode = 'gym_qr:tok-mixed';
    comp.submitScan();
    expect(scannedPayloads[3]).toEqual({ code: 'gym_qr:tok-mixed', method: 'QR' });

    comp.ngOnDestroy();
  });

  function scannerFixture(scanCheckIn = vi.fn()) {
    const previewManualCheckIn = (code: string) => of({ ...preview, memberCode: code });
    TestBed.configureTestingModule({
      imports: [QrCheckinComponent],
      providers: [
        provideRouter([]), provideHttpClient(),
        { provide: GymApiService, useValue: { scanCheckIn, previewManualCheckIn, getCheckInHistory: () => of({ content: [] }) } }
      ]
    });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('requires a fresh identity check after a failed photo or cancellation and blocks concurrent scans', () => {
    const scan = vi.fn();
    const fixture = scannerFixture(scan);
    const comp = fixture.componentInstance;
    const root = fixture.nativeElement;
    comp.scanCode = 'APX-1001';
    comp.submitScan();
    fixture.detectChanges();
    expect(root.querySelector('.manual-preview').textContent).toContain(preview.memberName);
    expect(root.querySelector('.manual-preview img').getAttribute('src')).toBe(preview.avatarUrl);
    expect(root.querySelector('.manual-preview button.btn-primary').disabled).toBe(true);
    comp.confirmManual();
    expect(comp.handleDetectedQrValue('GYM_QR:another')).toBe(false);
    root.querySelector('.identity-check input').click();
    root.querySelector('.manual-preview img').dispatchEvent(new Event('error'));
    fixture.detectChanges();
    expect(comp.identityChecked).toBe(false);
    expect(root.querySelector('.identity-check').textContent).toContain('giấy tờ có ảnh');
    root.querySelector('.manual-preview button.btn-secondary').click();
    fixture.detectChanges();
    expect(comp.manualPreview()).toBeNull();
    expect(comp.identityChecked).toBe(false);
    expect(scan).not.toHaveBeenCalled();
  });

  it('shows the member, expiry date and days remaining after a QR scan including the last valid day', () => {
    const result = { ...preview, id: 1, allowed: true, status: 'CHECKED_IN', packageName: 'Gym',
      checkInTime: '2026-12-29T07:00:00', membershipEndDate: '2026-12-31', daysRemaining: 2 };
    const scan = vi.fn().mockReturnValueOnce(of(result)).mockReturnValueOnce(of({
      ...result, membershipEndDate: '2026-12-29', daysRemaining: 0, avatarUrl: null
    }));
    const fixture = scannerFixture(scan);
    const comp = fixture.componentInstance;
    const root = fixture.nativeElement;
    comp.handleDetectedQrValue('GYM_QR:first');
    fixture.detectChanges();
    expect(root.querySelector('.result-allowed img').getAttribute('src')).toBe(preview.avatarUrl);
    expect(root.querySelector('.result-allowed').textContent).toContain(comp.i18n.formatDate('2026-12-31'));
    expect(root.querySelector('.remaining-days').textContent).toContain('Còn 2 ngày');
    comp.handleDetectedQrValue('GYM_QR:second');
    fixture.detectChanges();
    expect(root.querySelector('.missing-photo')).toBeTruthy();
    expect(root.querySelector('.remaining-days').textContent).toContain('Hết hạn hôm nay');
  });

  it('releases the camera and offers manual check-in when the browser cannot read frames', async () => {
    const stop = vi.fn();
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true, value: { getUserMedia: async () => ({ getTracks: () => [{ stop }] }) }
    });
    const canvas = vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);
    const scan = vi.fn(() => of({ id: 1, allowed: true, status: 'CHECKED_IN' }));
    const fixture = scannerFixture(scan);
    const comp = fixture.componentInstance;
    try {
      await comp.startCamera();
      expect(stop).toHaveBeenCalledTimes(1);
      expect(comp.cameraActive()).toBe(false);
      expect(comp.startingCamera()).toBe(false);
      expect(comp.cameraError()).toContain('nhập mã thủ công');
      expect(scan).not.toHaveBeenCalled();
      comp.scanCode = 'APX-1001';
      comp.submitScan();
      fixture.detectChanges();
      expect(scan).not.toHaveBeenCalled();
      fixture.nativeElement.querySelector('.identity-check input').click();
      fixture.detectChanges();
      fixture.nativeElement.querySelector('.manual-preview button.btn-primary').click();
      expect(scan).toHaveBeenCalledExactlyOnceWith({ code: 'APX-1001', method: 'MANUAL', verifiedMemberId: 10 });
    } finally {
      canvas.mockRestore();
      fixture.destroy();
    }
  });

  it('releases a late camera stream if staff already left the scanner', async () => {
    const stop = vi.fn();
    let allow!: () => void;
    const permission = new Promise<void>(resolve => { allow = resolve; });
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: { getUserMedia: async () => {
        await permission;
        return { getTracks: () => [{ stop }] };
      } }
    });
    const fixture = scannerFixture();
    const comp = fixture.componentInstance;
    const opening = comp.startCamera();
    fixture.destroy();
    allow();
    await opening;
    try {
      expect(stop).toHaveBeenCalledTimes(1);
      expect(comp.cameraActive()).toBe(false);
      expect(comp.startingCamera()).toBe(false);
    } finally {
      comp.stopCamera();
    }
  });

  it('serializes manual, camera and uploaded QR scans even when the network is slow', () => {
    const result = new Subject<unknown>();
    const scan = vi.fn(() => result);
    const comp = scannerFixture(scan).componentInstance;
    comp.scanCode = 'APX-123';
    comp.scanMethod = 'MANUAL';
    comp.decodingImage.set(true);
    comp.submitScan();
    expect(comp.handleDetectedQrValue('GYM_QR:one')).toBe(false);
    expect(scan).not.toHaveBeenCalled();
    comp.decodingImage.set(false);
    expect(comp.handleDetectedQrValue('GYM_QR:one')).toBe(true);
    comp.submitScan();
    expect(scan).toHaveBeenCalledTimes(1);
    expect(comp.scanning()).toBe(true);
    result.complete();
    comp.submitScan();
    expect(scan).toHaveBeenCalledTimes(1);
    comp.identityChecked = true;
    comp.confirmManual();
    expect(scan).toHaveBeenCalledTimes(2);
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

  it('keeps the rotated member QR when an earlier background refresh returns late', () => {
    const oldCard = new Subject<{ qrPayload: string }>();
    const page = of({ content: [], last: true });
    const api = {
      getMyQr: () => oldCard,
      rotateMyQr: () => of({ qrPayload: 'GYM_QR:current' }),
      getMyMemberships: () => of({ content: [{ status: 'ACTIVE', validForUse: true }] }),
      getCheckInHistory: () => page
    };
    TestBed.configureTestingModule({
      imports: [MemberMyQrComponent],
      providers: [provideRouter([]), provideHttpClient(), { provide: GymApiService, useValue: api }]
    });
    const comp = TestBed.createComponent(MemberMyQrComponent).componentInstance;
    comp.loading.set(false);
    comp.loadAll(true);
    comp.rotateQr();
    oldCard.next({ qrPayload: 'GYM_QR:old' });
    oldCard.complete();
    expect(comp.qrData()?.qrPayload).toBe('GYM_QR:current');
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
    fixture.detectChanges();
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

    comp.resolveMembershipDisplay([{ ...currentValid, id: 99, ptOnly: true }, futureRenewal, currentValid], today);
    expect(comp.activeMembership()?.id).toBe(201);
    expect(comp.activeMembership()?.packageName).toBe('Standard Đang Tập');
    expect(comp.upcomingMembership()?.id).toBe(202);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('ngày có lịch PT');
    comp.resolveMembershipDisplay([{ ...currentValid, ptOnly: true }], today);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('ngày có lịch PT');
    expect(fixture.nativeElement.textContent).toContain('30 phút');
    comp.resolveMembershipDisplay([{ ...currentValid, validForUse: false, frozenUntil: today }], today);
    expect(comp.activeMembership()).toBeNull();
    expect(comp.fallbackMembershipMessage()).toContain('Bảo lưu đến hết');

    // Khi hội viên CHỈ có gói tương lai -> activeMembership là null, upcomingMembership hiển thị rõ gói chưa đến ngày hiệu lực
    comp.resolveMembershipDisplay([futureRenewal], today);
    expect(comp.activeMembership()).toBeNull();
    expect(comp.upcomingMembership()?.packageName).toBe('VIP Tháng Sau');
  });
});

describe('Login form', () => {
  function renderLogin() {
    const auth = { login: vi.fn(() => of({ fullName: 'Test' })), resetPassword: vi.fn(() => of({ data: true })) };
    TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: AuthService, useValue: auth }]
    });
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();
    const form: HTMLFormElement = fixture.nativeElement.querySelector('form');
    const email = form.querySelector<HTMLInputElement>('#loginEmail')!;
    const password = form.querySelector<HTMLInputElement>('#loginPassword')!;
    return { fixture, form, email, password, auth };
  }

  it('submits autofilled values even without input events and preserves the password exactly', async () => {
    const { fixture, form, email, password, auth } = renderLogin();
    await fixture.whenStable();
    email.value = 'admin@example.test';
    password.value = '  example only  ';
    form.querySelector<HTMLButtonElement>('.gp-eye-btn')!.click();
    fixture.detectChanges();
    form.requestSubmit();
    expect(auth.login).toHaveBeenCalledExactlyOnceWith('admin@example.test', '  example only  ', null);
    expect(fixture.componentInstance.displayError()).toBeNull();
  });

  it('rejects a cleared password and removes the stale warning when the user edits it', async () => {
    const { fixture, form, email, password, auth } = renderLogin();
    await fixture.whenStable();
    email.value = 'member@example.test';
    password.value = 'old value';
    for (const field of [email, password]) field.dispatchEvent(new Event('input', { bubbles: true }));
    password.value = '';
    form.requestSubmit();
    expect(auth.login).not.toHaveBeenCalled();
    expect(fixture.componentInstance.errorKey()).toBe('validation.loginRequired');
    password.value = 'corrected';
    password.dispatchEvent(new Event('input', { bubbles: true }));
    expect(fixture.componentInstance.displayError()).toBeNull();
  });

  it('redeems the one-time code without signing in and clears sensitive fields', () => {
    const { fixture, form, email, password, auth } = renderLogin();
    email.value = 'member@example.test';
    password.value = 'previous';
    form.querySelector<HTMLButtonElement>('.gp-link-btn')!.click();
    fixture.detectChanges();
    expect(password.value).toBe('');
    expect(password.autocomplete).toBe('new-password');
    const code = form.querySelector<HTMLInputElement>('input[name=resetCode]')!;
    code.value = 'fixture-code';
    password.value = 'test-only-password';
    form.requestSubmit();
    expect(auth.resetPassword).toHaveBeenCalledWith('member@example.test', 'fixture-code', 'test-only-password');
    expect(auth.login).not.toHaveBeenCalled();
    expect(fixture.componentInstance.resetting()).toBe(false);
    expect(code.value).toBe('');
    expect(password.value).toBe('');
    fixture.detectChanges();
    expect(password.autocomplete).toBe('current-password');
    expect(form.querySelector('input[name=resetCode]')).toBeNull();
  });
});

describe('Operations reporting', () => {
  it('shows the trainer report on screen without print or download actions', () => {
    const api = {
      operations: () => of({ from: '2026-10-01', through: '2026-12-20', expired: 0, renewed: 0, eligibleForReturn: 0, returned: 0,
        seats: 2, reserved: 2, attended: 1, absent: 1, sessionPay: 200000,
        trainers: [{ id: 1, name: 'Minh Anh', lessons: 2, attended: 1, absent: 1, sessionPay: 200000 }] }),
      getRevenueStats: () => of({ monthlyBreakdown: [] }),
      getMemberStats: () => of(null),
      getCheckInStats: () => of(null)
    };
    TestBed.configureTestingModule({
      imports: [ReportAnalyticsComponent], providers: [provideHttpClient(), { provide: GymApiService, useValue: api }]
    });
    const fixture = TestBed.createComponent(ReportAnalyticsComponent);
    fixture.detectChanges();
    const report = fixture.nativeElement.querySelector('section.ops');
    expect(report.querySelector('tbody').textContent).toContain('Minh Anh');
    expect(report.querySelector('button, a[download]')).toBeNull();
  });

  it('keeps trainer pay separate from revenue and handles empty rates', () => {
    TestBed.configureTestingModule({
      imports: [ReportAnalyticsComponent], providers: [provideHttpClient(), { provide: GymApiService, useValue: {} }]
    });
    const page = TestBed.createComponent(ReportAnalyticsComponent).componentInstance;
    page.operations.set({
      from:'2026-10-01', through:'2026-12-20', expired:4, renewed:3, eligibleForReturn:5, returned:2, seats:0, reserved:0,
      attended:8, absent:2, sessionPay:200000, trainers:[]
    });
    page.revenue.set({
      totalRevenue:5000000, currentMonthRevenue:800000, previousMonthRevenue:0, totalReceived:4800000, currentMonthReceived:700000,
      totalSuccessfulTransactions:1, monthlyBreakdown:[{year:2026, month:12, revenue:800000, received:700000, transactionCount:1}] });
    const metrics = Object.fromEntries(page.metrics().map(m => [m.label, m.value]));
    expect(metrics['sessionPay']).toBe(200000);
    expect(metrics['periodRevenue']).toBe(800000);
    expect(metrics['periodReceived']).toBe(700000);
    expect(metrics['afterPt']).toBe(500000);
    expect(metrics['balance']).toBeUndefined();
    expect(metrics['returnRate']).toBe('40.0% (2/5)');
    expect(metrics['renewals']).toBe('75.0% (3/4)');
    expect(metrics['occupancy']).toBe('—');
    expect(metrics['absence']).toBe('20.0% (2/10)');
  });
});
