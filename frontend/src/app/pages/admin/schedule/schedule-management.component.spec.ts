import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { ScheduleManagementComponent } from './schedule-management.component';
import { ScheduleDto } from '../../../core/models/api.models';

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
});
