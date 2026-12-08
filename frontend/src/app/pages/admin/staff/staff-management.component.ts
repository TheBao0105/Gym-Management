import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  EmployeeDto,
  EmployeeShift,
  EmployeeStatus,
  GenderType
} from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-staff-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, TranslatePipe],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'employee.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'employee.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" (click)="openCreateModal()">
          {{ 'employee.addBtn' | t }}
        </button>
      </div>

      <!-- Filter -->
      <div class="gp-card gp-card-pad" style="margin-bottom: 18px;">
        <div class="gp-toolbar">
          <div class="gp-search-box">
            <input
              type="text"
              class="gp-input"
              [(ngModel)]="keyword"
              (keyup.enter)="search()"
              [placeholder]="'employee.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 180px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="ACTIVE">{{ 'employee.statusActiveOpt' | t }}</option>
            <option value="ON_LEAVE">{{ 'employee.statusOnLeaveOpt' | t }}</option>
            <option value="TERMINATED">{{ 'employee.statusTerminatedOpt' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'employee.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'employee.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadEmployees()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && employees().length === 0">
        <h3>{{ 'employee.emptyTitle' | t }}</h3>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && employees().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'employee.colCode' | t }}</th>
                <th>{{ 'employee.colEmployee' | t }}</th>
                <th>{{ 'employee.colPositionShift' | t }}</th>
                <th>{{ 'employee.colSalary' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let e of employees()">
                <td class="mono">{{ e.employeeCode }}</td>
                <td>
                  <div class="gp-cell-title">{{ e.fullName }}</div>
                  <div class="gp-cell-sub">{{ e.email }} · {{ e.phone || '—' }}</div>
                </td>
                <td>
                  <div>{{ e.position || ('employee.defaultPosition' | t) }}</div>
                  <div class="gp-cell-sub">{{ e.shift || 'FULL_TIME' }}</div>
                </td>
                <td class="tabular-nums">{{ e.salary ? (e.salary | number:'1.0-0') + ' ' + ('common.currencySymbol' | t) : '—' }}</td>
                <td>
                  <span class="gp-badge" [ngClass]="statusClass(e.status)">
                    {{ statusLabel(e.status) }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions">
                    <button type="button" class="btn btn-secondary btn-sm" (click)="openEditModal(e)">{{ 'common.edit' | t }}</button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="openStatusModal(e)">{{ 'common.status' | t }}</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <app-pagination
          [page]="page()"
          [size]="size"
          [totalElements]="totalElements()"
          [totalPages]="totalPages()"
          (pageChange)="onPageChange($event)"
        ></app-pagination>
      </div>

      <!-- Create / Edit Modal -->
      <div class="gp-modal-backdrop" *ngIf="modalOpen()" (click)="closeModals()">
        <div class="gp-modal gp-modal-lg" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ (editingEmployee() ? 'employee.editModalTitle' : 'employee.createModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <form (ngSubmit)="saveEmployee()">
            <div class="gp-modal-body">
              <div class="gp-modal-form-grid">
              <div class="gp-field">
                <label class="gp-label">{{ 'member.fullNameLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.fullName" name="fullName" required />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'member.emailLabel' | t }}</label>
                <input type="email" class="gp-input" [(ngModel)]="form.email" name="email" [disabled]="!!editingEmployee()" required />
              </div>
              <div class="gp-field" *ngIf="!editingEmployee()">
                <label class="gp-label">{{ 'member.initPasswordLabel' | t }}</label>
                <input type="password" class="gp-input" [(ngModel)]="form.password" name="password" [placeholder]="'auth.passwordMinPlaceholder' | t" minlength="6" required />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'member.phoneLabel' | t }}</label>
                <input type="tel" class="gp-input" [(ngModel)]="form.phone" name="phone" />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'employee.positionLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.position" name="position" [placeholder]="'employee.positionPlaceholder' | t" />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'employee.shiftLabel' | t }}</label>
                <select class="gp-select" [(ngModel)]="form.shift" name="shift">
                  <option value="FULL_TIME">{{ 'employee.shiftFullTime' | t }}</option>
                  <option value="MORNING">{{ 'employee.shiftMorning' | t }}</option>
                  <option value="AFTERNOON">{{ 'employee.shiftAfternoon' | t }}</option>
                  <option value="EVENING">{{ 'employee.shiftEvening' | t }}</option>
                </select>
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'employee.salaryLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.salary" name="salary" min="0" />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'employee.hireDateLabel' | t }}</label>
                <input type="date" class="gp-input" [(ngModel)]="form.hireDate" name="hireDate" />
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'member.genderLabel' | t }}</label>
                <select class="gp-select" [(ngModel)]="form.gender" name="gender">
                  <option value="">{{ 'common.selectOption' | t }}</option>
                  <option value="MALE">{{ 'common.gender.MALE' | t }}</option>
                  <option value="FEMALE">{{ 'common.gender.FEMALE' | t }}</option>
                  <option value="OTHER">{{ 'common.gender.OTHER' | t }}</option>
                </select>
              </div>
              <div class="gp-field">
                <label class="gp-label">{{ 'member.addressLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.address" name="address" />
              </div>
              </div>
            </div>
            <div class="gp-modal-footer">
              <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.cancel' | t }}</button>
              <button type="submit" class="btn btn-primary" [disabled]="submitting()">
                {{ (submitting() ? 'common.saving' : (editingEmployee() ? 'common.saveChanges' : 'employee.createSubmit')) | t }}
              </button>
            </div>
          </form>
        </div>
      </div>

      <!-- Status Modal -->
      <div class="gp-modal-backdrop" *ngIf="statusModalOpen()" (click)="closeModals()">
        <div class="gp-modal" style="max-width:440px;" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'employee.statusModalTitle' | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <p style="font-size:0.875rem;color:var(--gp-muted);">
              {{ 'employee.employeePrefix' | t }} <strong>{{ selectedEmployee()?.fullName }}</strong>
            </p>
            <div class="gp-field">
              <label class="gp-label">{{ 'member.newStatusLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="nextStatus" name="nextStatus">
                <option value="ACTIVE">{{ 'employee.statusOptActive' | t }}</option>
                <option value="ON_LEAVE">{{ 'employee.statusOptOnLeave' | t }}</option>
                <option value="TERMINATED">{{ 'employee.statusOptTerminated' | t }}</option>
              </select>
            </div>
            <label class="gp-checkbox-row" *ngIf="nextStatus === 'TERMINATED'">
              <input type="checkbox" [(ngModel)]="lockUserAccount" name="lockUserAccount" />
              <span>{{ 'employee.lockLinkedAccount' | t }}</span>
            </label>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.cancel' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="submitStatusChange()" [disabled]="submitting()">
              {{ 'member.updateBtn' | t }}
            </button>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; }
    .text-right { text-align: right; }
    .gp-modal-lg { max-width: 680px; }
    .gp-modal-form-grid {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 14px;
    }
    .gp-checkbox-row { display: flex; align-items: center; gap: 8px; font-size: 0.875rem; cursor: pointer; }
    @media (max-width: 640px) {
      .gp-modal-form-grid { grid-template-columns: 1fr; }
    }
  `]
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
  statusModalOpen = signal(false);
  selectedEmployee = signal<EmployeeDto | null>(null);

  nextStatus: EmployeeStatus = 'ACTIVE';
  lockUserAccount = true;

  form: {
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

  ngOnInit(): void {
    this.loadEmployees();
  }

  loadEmployees(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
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
    this.form = {
      fullName: '',
      email: '',
      password: '',
      phone: '',
      position: this.i18n.t('employee.defaultReceptionist'),
      shift: 'FULL_TIME',
      salary: null,
      hireDate: '',
      gender: '',
      address: ''
    };
    this.modalOpen.set(true);
  }

  openEditModal(e: EmployeeDto): void {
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
    if (!editing && (!this.form.password || this.form.password.trim().length < 6)) {
      this.toast.warning(this.i18n.t('validation.invalidPasswordTitle'), this.i18n.t('validation.initPasswordMin6'));
      return;
    }

    this.submitting.set(true);
    if (editing) {
      this.gymApi
        .updateEmployee(editing.id, {
          fullName: this.form.fullName.trim(),
          phone: this.form.phone.trim() || null,
          position: this.form.position.trim() || null,
          shift: this.form.shift,
          salary: this.form.salary || null,
          hireDate: this.form.hireDate || null,
          gender: (this.form.gender || null) as GenderType | null,
          address: this.form.address.trim() || null
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('employee.toastUpdated'));
            this.loadEmployees();
          },
          error: (err) => this.toast.error(this.i18n.t('notification.updateFailed'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    } else {
      this.gymApi
        .createEmployee({
          fullName: this.form.fullName.trim(),
          email: this.form.email.trim(),
          password: this.form.password.trim() || undefined,
          phone: this.form.phone.trim() || undefined,
          position: this.form.position.trim() || undefined,
          shift: this.form.shift,
          salary: this.form.salary || undefined,
          hireDate: this.form.hireDate || undefined,
          gender: (this.form.gender || undefined) as GenderType | undefined,
          address: this.form.address.trim() || undefined
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('employee.toastCreated'));
            this.loadEmployees();
          },
          error: (err) => this.toast.error(this.i18n.t('employee.toastCreateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    }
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
