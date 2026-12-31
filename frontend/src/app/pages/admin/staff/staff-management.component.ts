import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { collectPages, GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  EmployeeDto,
  EmployeeShift,
  EmployeeStatus,
  GenderType,
  UserDto
} from '../../../core/models/api.models';
import { finalize, Subscription } from 'rxjs';

const DEFAULT_EMPLOYEE_FORM: {
  fullName: string;
  email: string;
  password: string;
  phone: string;
  position: string;
  shift: EmployeeShift;
  salary: number | null;
  hireDate: string;
  gender: GenderType | '';
  address: string;
} = {
  fullName: '',
  email: '',
  password: '',
  phone: '',
  position: 'Lễ tân',
  shift: 'FULL_TIME',
  salary: null,
  hireDate: '',
  gender: '',
  address: ''
};

@Component({
  selector: 'app-staff-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, TranslatePipe],
  templateUrl: './staff-management.component.html',
  styleUrl: './staff-management.component.scss'
})
export class StaffManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  employees = signal<EmployeeDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  statusFilter: EmployeeStatus | '' = '';

  modalOpen = signal(false);
  editingEmployee = signal<EmployeeDto | null>(null);
  readonly unlinkedAccounts = signal<UserDto[]>([]);
  accountId: number | null = null;
  statusModalOpen = signal(false);
  selectedEmployee = signal<EmployeeDto | null>(null);

  nextStatus: EmployeeStatus = 'ACTIVE';
  lockUserAccount = true;

  form = { ...DEFAULT_EMPLOYEE_FORM };

  constructor() {
    watchGymChanges(() => {
      if (this.listRequest && !this.listRequest.closed) return false;
      if (this.submitting() || this.modalOpen() || this.statusModalOpen()) return false;
      return this.loadEmployees(true);
    });
  }

  ngOnInit(): void {
    this.loadEmployees();
  }

  private listRequest?: Subscription;

  loadEmployees(quiet = false): void {
    this.listRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.listRequest = this.gymApi
      .getEmployees({
        keyword: this.keyword.trim() || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.employees.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('employee.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadEmployees();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadEmployees();
  }

  openCreateModal(): void {
    this.editingEmployee.set(null);
    this.accountId = null;
    this.unlinkedAccounts.set([]);
    collectPages(page => this.gymApi.getUsers({ role: 'EMPLOYEE', status: 'ACTIVE', page, size: 100 })).subscribe({
      next: users => this.unlinkedAccounts.set(users.filter(user => user.profileLinked === false)),
      error: () => this.toast.error(this.i18n.t('employee.errorFallback'))
    });
    this.form = { ...DEFAULT_EMPLOYEE_FORM, position: this.i18n.t('employee.defaultReceptionist') };
    this.modalOpen.set(true);
  }

  selectAccount(id: number | null): void {
    const user = this.unlinkedAccounts().find(entry => entry.id === id);
    this.accountId = user?.id ?? null;
    this.form.fullName = user?.fullName ?? '';
    this.form.email = user?.email ?? '';
    this.form.phone = user?.phone ?? '';
    this.form.password = '';
  }

  openEditModal(e: EmployeeDto): void {
    this.accountId = null;
    this.editingEmployee.set(e);
    this.form = {
      fullName: e.fullName,
      email: e.email,
      password: '',
      phone: e.phone || '',
      position: e.position || '',
      shift: e.shift || 'FULL_TIME',
      salary: e.salary,
      hireDate: e.hireDate || '',
      gender: e.gender || '',
      address: e.address || ''
    };
    this.modalOpen.set(true);
  }

  openStatusModal(e: EmployeeDto): void {
    this.selectedEmployee.set(e);
    this.nextStatus = e.status;
    this.lockUserAccount = true;
    this.statusModalOpen.set(true);
  }

  closeModals(): void {
    if (this.submitting()) return;
    this.modalOpen.set(false);
    this.statusModalOpen.set(false);
  }

  saveEmployee(): void {
    if (!this.form.fullName.trim() || !this.form.email.trim()) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.nameAndEmailRequired'));
      return;
    }

    const editing = this.editingEmployee();
    if (!editing && !this.accountId && (!this.form.password || this.form.password.trim().length < 6)) {
      this.toast.warning(this.i18n.t('validation.invalidPasswordTitle'), this.i18n.t('validation.initPasswordMin6'));
      return;
    }

    this.submitting.set(true);
    const request = editing
      ? this.gymApi.updateEmployee(editing.id, {
          fullName: this.form.fullName.trim(),
          phone: this.form.phone.trim() || null,
          position: this.form.position.trim() || null,
          shift: this.form.shift,
          salary: this.form.salary || null,
          hireDate: this.form.hireDate || null,
          gender: this.form.gender || null,
          address: this.form.address.trim() || null
        })
      : this.gymApi.createEmployee({
          userId: this.accountId ?? undefined,
          fullName: this.form.fullName.trim(),
          email: this.form.email.trim(),
          password: this.form.password.trim() || undefined,
          phone: this.form.phone.trim() || undefined,
          position: this.form.position.trim() || undefined,
          shift: this.form.shift,
          salary: this.form.salary || undefined,
          hireDate: this.form.hireDate || undefined,
          gender: this.form.gender || undefined,
          address: this.form.address.trim() || undefined
        });

    request.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: () => {
        this.modalOpen.set(false);
        this.toast.success(this.i18n.t(editing ? 'employee.toastUpdated' : 'employee.toastCreated'));
        this.loadEmployees();
      },
      error: err => this.toast.error(
        this.i18n.t(editing ? 'notification.updateFailed' : 'employee.toastCreateError'),
        err?.error?.message || this.i18n.t('notification.checkDataRetry')
      )
    });
  }

  submitStatusChange(): void {
    const target = this.selectedEmployee();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .updateEmployeeStatus(
        target.id,
        this.nextStatus,
        this.nextStatus === 'TERMINATED' ? this.lockUserAccount : false
      )
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.statusModalOpen.set(false);
          this.toast.success(this.i18n.t('employee.toastStatusUpdated'));
          this.loadEmployees();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
      });
  }

  statusLabel(s: EmployeeStatus): string {
    if (s === 'ACTIVE') return this.i18n.t('employee.statusActive');
    if (s === 'ON_LEAVE') return this.i18n.t('employee.statusOnLeave');
    return this.i18n.t('employee.statusTerminated');
  }

  statusClass(s: EmployeeStatus): string {
    if (s === 'ACTIVE') return 'gp-badge-success';
    if (s === 'ON_LEAVE') return 'gp-badge-warning';
    return 'gp-badge-danger';
  }
}
