import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { I18nService } from '../../../core/services/ui/i18n.service';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { AccountManagementComponent } from './account-management.component';
import { MemberManagementComponent } from '../members/member-management.component';
import { StaffManagementComponent } from '../staff/staff-management.component';
import { AuthService } from '../../../core/services/auth.service';

describe('Manual account passwords', () => {
  function accounts(admin: boolean) {
    const users = [
      { id: 1, email: 'admin@example.com', fullName: 'Admin', role: 'ADMIN', status: 'ACTIVE' },
      { id: 2, email: 'trainer@example.com', fullName: 'Trainer', role: 'TRAINER', status: 'ACTIVE' },
      { id: 3, email: 'staff@example.com', fullName: 'Staff', role: 'EMPLOYEE', status: 'LOCKED' }
    ];
    const auth = {
      isAdmin: () => admin,
      currentUser: () => admin ? users[0] : { ...users[2], status: 'ACTIVE' },
      changePassword: vi.fn(() => of(undefined)),
      setUserPassword: vi.fn(() => of(undefined))
    };
    const api = {
      getUsers: vi.fn(() => of({ content: users, totalElements: users.length, totalPages: 1 })),
      updateUser: vi.fn(() => of({}))
    };
    TestBed.configureTestingModule({ imports: [AccountManagementComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: AuthService, useValue: auth },
      { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(AccountManagementComponent);
    fixture.detectChanges();
    return { fixture, page: fixture.componentInstance, auth, api };
  }

  it('lets an admin maintain the check-in photo on member accounts', async () => {
    const { fixture, page, api } = accounts(true);
    const current = { ...page.users()[1], role: 'MEMBER' as const, avatarUrl: '/old.jpg' };
    page.openEditModal(current);
    fixture.detectChanges();
    await fixture.whenStable();
    const field = fixture.nativeElement.querySelector('input[name=avatarUrl]');
    expect(field.value).toBe('/old.jpg');
    field.value = ' /photos/an.jpg ';
    field.dispatchEvent(new Event('input'));
    page.saveUser();
    expect(api.updateUser).toHaveBeenCalledExactlyOnceWith(current.id, expect.objectContaining({ avatarUrl: '/photos/an.jpg' }));
  });

  it('saves name and role with one request and preserves the avatar', () => {
    const { page, api } = accounts(true);
    const current = { ...page.users()[1], avatarUrl: '/coach.png' };
    page.openEditModal(current);
    page.userForm.fullName = 'New name';
    page.userForm.role = 'EMPLOYEE';
    page.saveUser();
    expect(api.updateUser).toHaveBeenCalledExactlyOnceWith(current.id, {
      fullName: 'New name', phone: null, avatarUrl: '/coach.png', role: 'EMPLOYEE'
    });
  });

  it('only sets the selected active non-admin password after confirmation and clears the form', () => {
    const { page, fixture, auth } = accounts(true);
    const rows = fixture.nativeElement.querySelectorAll('tbody tr');
    const label = TestBed.inject(I18nService).t('user.setPassword');
    expect(rows[0].textContent).not.toContain(label);
    expect(rows[2].textContent).not.toContain(label);
    const action = Array.from<HTMLButtonElement>(rows[1].querySelectorAll('button'))
      .find(btn => btn.textContent?.trim() === label);
    action!.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('input[name=currentPassword]')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('trainer@example.com');
    page.pwdForm.newPassword = 'chosenPass';
    page.pwdForm.confirmPassword = 'different';
    page.submitChangePassword();
    expect(auth.setUserPassword).not.toHaveBeenCalled();
    page.pwdForm.confirmPassword = 'chosenPass';
    page.submitChangePassword();
    expect(auth.setUserPassword).toHaveBeenCalledWith(2, 'chosenPass');
    expect(auth.changePassword).not.toHaveBeenCalled();
    expect(page.pwdForm.newPassword).toBe('');
    expect(page.passwordTarget()).toBeNull();
    expect(page.activeTab()).toBe('users');
  });

  it('lets employees change only their own password without fetching other accounts', () => {
    const { page, fixture, auth, api } = accounts(false);
    expect(fixture.nativeElement.querySelector('input[name=currentPassword]')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('table')).toBeNull();
    page.switchTab('users');
    expect(page.activeTab()).toBe('security');
    page.pwdForm = { currentPassword: '', newPassword: 'chosenPass', confirmPassword: 'chosenPass' };
    page.submitChangePassword();
    expect(auth.changePassword).not.toHaveBeenCalled();
    page.pwdForm.currentPassword = 'currentPass';
    page.submitChangePassword();
    expect(auth.changePassword).toHaveBeenCalledWith('currentPass', 'chosenPass');
    expect(auth.setUserPassword).not.toHaveBeenCalled();
    expect(api.getUsers).not.toHaveBeenCalled();
  });

  it('clears the selected account and password on cancel before the admin changes their own', () => {
    const { page, auth } = accounts(true);
    page.switchTab('security', page.users()[1]);
    page.pwdForm.newPassword = 'notSubmitted';
    page.switchTab('users');
    page.switchTab('security');
    expect(page.pwdForm.newPassword).toBe('');
    page.pwdForm = { currentPassword: 'oldAdmin', newPassword: 'newAdmin', confirmPassword: 'newAdmin' };
    page.submitChangePassword();
    expect(auth.changePassword).toHaveBeenCalledWith('oldAdmin', 'newAdmin');
    expect(auth.setUserPassword).not.toHaveBeenCalled();
  });
});

describe('Password validation consistency in Member and Staff creation vs update', () => {
  it('requires password >= 6 chars on creation but allows updating without password', async () => {
    const createMember = vi.fn(() => of({}));
    const updateMember = vi.fn(() => of({}));
    const createEmployee = vi.fn(() => of({}));
    let updateEmployeeCalled = false;

    await TestBed.configureTestingModule({
      imports: [MemberManagementComponent, StaffManagementComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: GymApiService,
          useValue: {
            getMembers: () => of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }),
            getPackages: () => of({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0, first: true, last: true }),
            getEmployees: () => of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }),
            createMember,
            updateMember,
            getUsers: () => of({ page: 0, totalPages: 1, last: true, content: [
              { id: 83, fullName: 'Lễ tân', email: 'desk@example.com', profileLinked: false },
              { id: 84, fullName: 'Đã liên kết', email: 'linked@example.com', profileLinked: true }
            ] }),
            createEmployee,
            updateEmployee: () => {
              updateEmployeeCalled = true;
              return of({});
            }
          }
        }
      ]
    }).compileComponents();

    const memberComp = TestBed.createComponent(MemberManagementComponent).componentInstance;
    memberComp.openCreateModal();
    memberComp.memberForm.fullName = 'Hội viên Mới';
    memberComp.memberForm.email = 'hv@gympro.vn';
    memberComp.memberForm.password = '123'; // < 6 chars
    memberComp.saveMember();
    expect(createMember).not.toHaveBeenCalled();

    memberComp.memberForm.password = '123456'; // valid >= 6 chars
    memberComp.saveMember();
    expect(createMember).toHaveBeenCalledWith(expect.objectContaining({
      email: 'hv@gympro.vn', password: '123456', phone: undefined, gender: undefined, heightCm: undefined
    }));
    expect(memberComp.assignModalOpen()).toBe(false);
    expect(memberComp.qrModalOpen()).toBe(false);

    // Updating existing member does not require password
    memberComp.editingMember.set({ id: 10, fullName: 'HV Cũ', email: 'hv@gympro.vn' } as any);
    memberComp.memberForm.password = '';
    memberComp.saveMember();
    expect(updateMember).toHaveBeenCalledWith(10, {
      fullName: 'Hội viên Mới', phone: null, gender: null, dateOfBirth: null,
      address: null, heightCm: null, weightKg: null, notes: null
    });
    memberComp.openCreateModal();
    expect(memberComp.memberForm.fullName).toBe('');
    expect(memberComp.memberForm.email).toBe('');

    const staffComp = TestBed.createComponent(StaffManagementComponent).componentInstance;
    staffComp.openCreateModal();
    staffComp.form.fullName = 'Nhân viên Mới';
    staffComp.form.email = 'nv@gympro.vn';
    staffComp.form.password = ''; // empty
    staffComp.saveEmployee();
    expect(createEmployee).not.toHaveBeenCalled();

    staffComp.form.password = 'Staff@123';
    staffComp.saveEmployee();
    expect(createEmployee).toHaveBeenCalledWith(expect.objectContaining({ password: 'Staff@123', userId: undefined }));

    staffComp.openCreateModal();
    expect(staffComp.unlinkedAccounts().map(u => u.id)).toEqual([83]);
    staffComp.selectAccount(83);
    staffComp.saveEmployee();
    expect(createEmployee).toHaveBeenCalledTimes(2);
    expect(createEmployee).toHaveBeenLastCalledWith(expect.objectContaining({ userId: 83, password: undefined }));
    staffComp.openCreateModal();
    expect(staffComp.accountId).toBeNull();

    // Updating existing employee does not require password
    staffComp.openEditModal({ id: 20, fullName: 'NV Cũ', email: 'nv@gympro.vn' } as any);
    staffComp.form.password = '';
    staffComp.saveEmployee();
    expect(updateEmployeeCalled).toBe(true);
  });
});
