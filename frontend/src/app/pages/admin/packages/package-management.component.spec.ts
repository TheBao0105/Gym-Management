import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Subject, of } from 'rxjs';
import { vi } from 'vitest';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { PackageManagementComponent } from './package-management.component';
import { AuthService } from '../../../core/services/auth.service';
import { PackageDto } from '../../../core/models/api.models';

describe('Package duration and coaching credits', () => {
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
});
