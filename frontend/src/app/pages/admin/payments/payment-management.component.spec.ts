import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { ToastService } from '../../../core/services/ui/toast.service';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { MemberPortalDashboardComponent } from '../../member/portal-dashboard/member-portal-dashboard.component';
import { MemberPaymentComponent } from '../../member/payment/member-payment.component';
import { PaymentManagementComponent } from './payment-management.component';
import { AuthService } from '../../../core/services/auth.service';
import { MembershipDto, PaymentDto } from '../../../core/models/api.models';
import { getSepayStatus } from '../../../core/testing/sepay.fixture';

describe('VietQR reopen validation in Member & Admin payment screens', () => {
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

describe('MB Bank VietQR Modal details, reopen without duplicate 409, and status sync', () => {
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
