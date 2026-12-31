import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, ActivatedRouteSnapshot, convertToParamMap, provideRouter, RouterStateSnapshot } from '@angular/router';
import { routes } from '../../app.routes';
import { roleGuard } from '../../core/guards/role.guard';
import { provideHttpClient } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { I18nService } from '../../core/services/ui/i18n.service';
import { GymApiService } from '../../core/services/api/gym-api.service';
import { BookingManagementComponent } from '../admin/bookings/booking-management.component';
import { TrainerPortalComponent } from './trainer-portal.component';
import { MemberHistoryComponent } from '../member/history/member-history.component';
import { AuthService } from '../../core/services/auth.service';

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
