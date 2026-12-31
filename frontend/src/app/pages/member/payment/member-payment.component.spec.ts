import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Subject, of } from 'rxjs';
import { vi } from 'vitest';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { MemberPaymentComponent } from './member-payment.component';
import { MembershipDto, PackageDto } from '../../../core/models/api.models';
import { getSepayStatus } from '../../../core/testing/sepay.fixture';

describe('Availability, renewals and PT plans', () => {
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
});

describe('Purchase eligibility and confirmation', () => {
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
});
