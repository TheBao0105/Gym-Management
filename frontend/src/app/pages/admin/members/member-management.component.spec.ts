import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApiService } from '../../../core/services/api/api.service';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { I18nService } from '../../../core/services/ui/i18n.service';
import { ToastService } from '../../../core/services/ui/toast.service';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { MemberProfileComponent } from '../../member/profile/member-profile.component';
import { PaymentManagementComponent } from '../payments/payment-management.component';
import { BookingManagementComponent } from '../bookings/booking-management.component';
import { MemberManagementComponent } from './member-management.component';
import { MembershipManagementComponent } from '../memberships/membership-management.component';
import { QrCheckinComponent } from '../qr-checkin/qr-checkin.component';
import { AuthService } from '../../../core/services/auth.service';
import { MemberDto } from '../../../core/models/api.models';
import { getSepayStatus } from '../../../core/testing/sepay.fixture';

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
