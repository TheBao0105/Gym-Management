import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Observable, Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { MemberMyQrComponent } from './member-my-qr.component';
import { MemberPortalDashboardComponent } from '../portal-dashboard/member-portal-dashboard.component';
import { MemberManagementComponent } from '../../admin/members/member-management.component';
import { AuthService } from '../../../core/services/auth.service';
import { MemberDto, MembershipDto } from '../../../core/models/api.models';

describe('Membership status and QR access', () => {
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

describe('MemberMyQrComponent QR image source normalization', () => {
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

describe('QR lookup, rotation and membership selection', () => {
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
