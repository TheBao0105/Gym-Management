import { CatalogComponent } from '../../public/catalog.component';
import { RegisterComponent } from '../register/register.component';
import { RouterTestingHarness } from '@angular/router/testing';
import { StorageService } from '../../../core/services/storage.service';
import { LoginComponent } from './login.component';
import { TestBed } from '@angular/core/testing';
import { convertToParamMap, provideRouter, Router } from '@angular/router';
import { routes } from '../../../app.routes';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { environment } from '../../../../environments/environment';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { MemberPaymentComponent } from '../../member/payment/member-payment.component';
import { AuthService, authTarget } from '../../../core/services/auth.service';
import { getSepayStatus } from '../../../core/testing/sepay.fixture';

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

  function spyOnLoginNavigation() {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        { provide: StorageService, useValue: { getItem: () => null, getJson: () => null, removeItem: vi.fn() } }
      ]
    });
    return vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  }

  it.each([
    ['MEMBER', '1', '/portal/payment'],
    ['MEMBER', '42', '/portal/payment'],
    ['MEMBER', '9007199254740991', '/portal/payment'],
    ['MEMBER', null, '/portal/dashboard'],
    ['MEMBER', '-1', '/portal/dashboard'],
    ['MEMBER', '0', '/portal/dashboard'],
    ['MEMBER', '1e5', '/portal/dashboard'],
    ['MEMBER', '/admin/dashboard', '/portal/dashboard'],
    ['MEMBER', '9007199254740992', '/portal/dashboard'],
    ['ADMIN', '42', '/admin/dashboard'],
    ['TRAINER', '42', '/trainer/dashboard'],
  ] as const)('redirects %s with package ID %s to %s', (role, packageId, destination) => {
    const navigate = spyOnLoginNavigation();
    const target = authTarget(convertToParamMap({ packageId, next: '/admin/dashboard' }));

    TestBed.inject(AuthService).redirectByRole(role, target);

    expect(navigate).toHaveBeenCalledTimes(1);
    if (destination === '/portal/payment') {
      expect(navigate).toHaveBeenCalledWith([destination], { queryParams: { packageId } });
    } else {
      expect(navigate).toHaveBeenCalledWith([destination]);
    }
  });

  it('returns a member to the requested AI coach page after login', () => {
    const navigate = spyOnLoginNavigation();
    TestBed.inject(AuthService).redirectByRole('MEMBER', authTarget(convertToParamMap({ next: 'ai-coach' })));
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
