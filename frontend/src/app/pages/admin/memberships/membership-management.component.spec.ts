import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { MemberPaymentComponent } from '../../member/payment/member-payment.component';
import { MembershipManagementComponent } from './membership-management.component';
import { AuthService } from '../../../core/services/auth.service';
import { MembershipDto } from '../../../core/models/api.models';
import { getSepayStatus } from '../../../core/testing/sepay.fixture';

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
