import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Observable, of } from 'rxjs';
import { vi } from 'vitest';
import { ToastService } from '../../../core/services/ui/toast.service';
import { GymApiService, toLocalIsoDateTime } from '../../../core/services/api/gym-api.service';
import { MemberBookingComponent } from './member-booking.component';
import { MembershipDto, ScheduleDto } from '../../../core/models/api.models';

describe('Booking with an eligible membership', () => {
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

describe('MemberBookingComponent local Vietnam datetime formatting', () => {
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
