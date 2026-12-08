import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  TrainerDto,
  TrainerScheduleItemDto,
  TrainerStatus
} from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-trainer-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'trainer.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'trainer.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" (click)="openCreateModal()">
          {{ 'trainer.addBtn' | t }}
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
              [placeholder]="'trainer.searchPlaceholder' | t"
            />
          </div>
          <input
            type="text"
            class="gp-input"
            style="width: 190px;"
            [(ngModel)]="specialtyFilter"
            (keyup.enter)="search()"
            [placeholder]="'trainer.specialtyPlaceholder' | t"
          />
          <select class="gp-select" style="width: 170px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="ACTIVE">{{ 'trainer.statusActiveOpt' | t }}</option>
            <option value="ON_LEAVE">{{ 'trainer.statusOnLeaveOpt' | t }}</option>
            <option value="INACTIVE">{{ 'trainer.statusInactiveOpt' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'trainer.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'trainer.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadTrainers()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && trainers().length === 0">
        <h3>{{ 'trainer.emptyTitle' | t }}</h3>
        <p>{{ 'trainer.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && trainers().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'trainer.colCode' | t }}</th>
                <th>{{ 'trainer.colTrainer' | t }}</th>
                <th>{{ 'trainer.colSpecialty' | t }}</th>
                <th>{{ 'trainer.colExpRate' | t }}</th>
                <th>{{ 'trainer.colContact' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let t of trainers()">
                <td class="mono">{{ t.code }}</td>
                <td>
                  <div class="gp-cell-title">
                    {{ t.fullName }}
                    <span *ngIf="t.nickname" class="gp-cell-sub">({{ t.nickname }})</span>
                  </div>
                  <div class="gp-cell-sub">{{ t.bio || '—' }}</div>
                </td>
                <td>
                  <div class="gp-tags">
                    <span class="gp-badge gp-badge-info" *ngFor="let sp of t.specialties">{{ sp }}</span>
                    <span *ngIf="!t.specialties.length" class="gp-cell-sub">{{ 'common.notUpdated' | t }}</span>
                  </div>
                </td>
                <td class="tabular-nums">
                  <div>{{ 'common.yearsExp' | t: { years: t.experienceYears ?? 0 } }}</div>
                  <div class="gp-cell-sub" *ngIf="t.hourlyRate">{{ t.hourlyRate | number:'1.0-0' }} {{ 'common.perHour' | t }}</div>
                </td>
                <td>
                  <div class="tabular-nums">{{ t.phone || '—' }}</div>
                  <div class="gp-cell-sub">{{ t.email || '—' }}</div>
                </td>
                <td>
                  <span class="gp-badge" [ngClass]="statusClass(t.status)">
                    {{ statusLabel(t.status) }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions">
                    <button type="button" class="btn btn-secondary btn-sm" (click)="viewSchedules(t)">{{ 'trainer.schedulesBtn' | t }}</button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="openEditModal(t)">{{ 'common.edit' | t }}</button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="cycleStatus(t)">{{ 'common.changeStatus' | t }}</button>
                    <button
                      type="button"
                      class="btn btn-danger btn-sm"
                      *ngIf="auth.isAdmin()"
                      (click)="askDelete(t)"
                    >
                      {{ 'common.delete' | t }}
                    </button>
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
            <h3>{{ (editingTrainer() ? 'trainer.editModalTitle' : 'trainer.createModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <form (ngSubmit)="saveTrainer()">
            <div class="gp-modal-body">
              <div class="gp-modal-form-grid">
              <div class="gp-field" *ngIf="!editingTrainer()">
                <label class="gp-label">{{ 'trainer.codeLabel' | t }}</label>
                <input type="text" class="gp-input mono" [(ngModel)]="form.code" name="code" placeholder="PT-005" required />
              </div>

              <div class="gp-field" [class.gp-col-span-2]="!!editingTrainer()">
                <label class="gp-label">{{ 'member.fullNameLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.fullName" name="fullName" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'trainer.nicknameLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.nickname" name="nickname" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'member.phoneLabel' | t }}</label>
                <input type="tel" class="gp-input" [(ngModel)]="form.phone" name="phone" />
              </div>

              <div class="gp-field">
                <label class="gp-label">Email</label>
                <input type="email" class="gp-input" [(ngModel)]="form.email" name="email" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'trainer.expYearsLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.experienceYears" name="experienceYears" min="0" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'trainer.hourlyRateLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.hourlyRate" name="hourlyRate" min="0" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'trainer.specialtiesLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="specialtiesText" name="specialtiesText" [placeholder]="'trainer.specialtiesPlaceholder' | t" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'trainer.certsLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="certificationsText" name="certificationsText" [placeholder]="'trainer.certsPlaceholder' | t" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'trainer.bioLabel' | t }}</label>
                <textarea class="gp-textarea" rows="2" [(ngModel)]="form.bio" name="bio"></textarea>
              </div>
              </div>
            </div>
            <div class="gp-modal-footer">
              <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.cancel' | t }}</button>
              <button type="submit" class="btn btn-primary" [disabled]="submitting()">
                {{ (submitting() ? 'common.saving' : (editingTrainer() ? 'common.saveChanges' : 'trainer.createSubmit')) | t }}
              </button>
            </div>
          </form>
        </div>
      </div>

      <!-- Schedules Modal -->
      <div class="gp-modal-backdrop" *ngIf="schedulesModalOpen()" (click)="schedulesModalOpen.set(false)">
        <div class="gp-modal gp-modal-lg" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'trainer.scheduleModalTitle' | t: { name: selectedTrainer()?.fullName } }}</h3>
            <button type="button" class="gp-modal-close" (click)="schedulesModalOpen.set(false)">✕</button>
          </div>
          <div class="gp-modal-body">
            <div class="gp-state-box" *ngIf="loadingSchedules()" style="padding:24px;">
              <div class="gp-spinner"></div>
              <p>{{ 'trainer.loadingSchedules' | t }}</p>
            </div>

            <div class="gp-state-box" *ngIf="!loadingSchedules() && trainerSchedules().length === 0" style="padding:24px;">
              <h3>{{ 'trainer.emptySchedules' | t }}</h3>
            </div>

            <div class="gp-list" *ngIf="!loadingSchedules() && trainerSchedules().length > 0">
              <div class="gp-list-item" *ngFor="let s of trainerSchedules()">
                <div>
                  <div class="gp-cell-title">{{ s.title }}</div>
                  <div class="gp-cell-sub">{{ s.roomName }} · {{ formatDateTime(s.startTime) }} → {{ formatTime(s.endTime) }}</div>
                </div>
                <div style="display:flex;align-items:center;gap:8px;">
                  <span class="gp-badge gp-badge-info tabular-nums">{{ s.bookedCount }}/{{ s.capacity }}</span>
                  <span class="gp-badge" [ngClass]="s.status === 'SCHEDULED' ? 'gp-badge-success' : 'gp-badge-neutral'">{{ s.status }}</span>
                </div>
              </div>
            </div>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="schedulesModalOpen.set(false)">{{ 'common.close' | t }}</button>
          </div>
        </div>
      </div>

      <app-confirm-dialog
        [open]="deleteDialogOpen()"
        [title]="'trainer.deleteTitle' | t"
        [message]="'trainer.deleteMessage' | t: { name: deletingTrainer()?.fullName || '' }"
        [confirmText]="'trainer.deleteConfirm' | t"
        variant="danger"
        [loading]="submitting()"
        (cancelled)="deleteDialogOpen.set(false)"
        (confirmed)="confirmDelete()"
      ></app-confirm-dialog>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-tags { display: flex; flex-wrap: wrap; gap: 4px; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; flex-wrap: wrap; }
    .text-right { text-align: right; }
    .gp-modal-lg { max-width: 680px; }
    .gp-modal-form-grid {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 14px;
    }
    .gp-col-span-2 { grid-column: span 2; }
    .gp-list { display: flex; flex-direction: column; gap: 10px; }
    .gp-list-item {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 12px;
      border-radius: 10px;
      border: 1px solid var(--gp-border);
      background: #f8fafc;
    }
    @media (max-width: 640px) {
      .gp-modal-form-grid { grid-template-columns: 1fr; }
      .gp-col-span-2 { grid-column: span 1; }
    }
  `]
})
export class TrainerManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  trainers = signal<TrainerDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  specialtyFilter = '';
  statusFilter: TrainerStatus | '' = '';

  modalOpen = signal(false);
  editingTrainer = signal<TrainerDto | null>(null);
  schedulesModalOpen = signal(false);
  loadingSchedules = signal(false);
  selectedTrainer = signal<TrainerDto | null>(null);
  trainerSchedules = signal<TrainerScheduleItemDto[]>([]);

  deleteDialogOpen = signal(false);
  deletingTrainer = signal<TrainerDto | null>(null);

  form = {
    code: '',
    fullName: '',
    nickname: '',
    phone: '',
    email: '',
    experienceYears: 2,
    hourlyRate: 500000,
    bio: ''
  };
  specialtiesText = '';
  certificationsText = '';

  ngOnInit(): void {
    this.loadTrainers();
  }

  loadTrainers(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getTrainers({
        keyword: this.keyword.trim() || undefined,
        specialty: this.specialtyFilter.trim() || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.trainers.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('trainer.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadTrainers();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadTrainers();
  }

  openCreateModal(): void {
    this.editingTrainer.set(null);
    this.form = { code: '', fullName: '', nickname: '', phone: '', email: '', experienceYears: 2, hourlyRate: 500000, bio: '' };
    this.specialtiesText = '';
    this.certificationsText = '';
    this.modalOpen.set(true);
  }

  openEditModal(t: TrainerDto): void {
    this.editingTrainer.set(t);
    this.form = {
      code: t.code,
      fullName: t.fullName,
      nickname: t.nickname || '',
      phone: t.phone || '',
      email: t.email || '',
      experienceYears: t.experienceYears ?? 0,
      hourlyRate: t.hourlyRate ?? 0,
      bio: t.bio || ''
    };
    this.specialtiesText = (t.specialties || []).join(', ');
    this.certificationsText = (t.certifications || []).join(', ');
    this.modalOpen.set(true);
  }

  closeModals(): void {
    if (!this.submitting()) {
      this.modalOpen.set(false);
    }
  }

  saveTrainer(): void {
    if (!this.form.fullName.trim() || (!this.editingTrainer() && !this.form.code.trim())) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.trainerCodeAndNameRequired'));
      return;
    }

    const specialties = this.specialtiesText.split(',').map((s) => s.trim()).filter(Boolean);
    const certifications = this.certificationsText.split(',').map((s) => s.trim()).filter(Boolean);

    this.submitting.set(true);
    const editing = this.editingTrainer();
    if (editing) {
      this.gymApi
        .updateTrainer(editing.id, {
          fullName: this.form.fullName.trim(),
          nickname: this.form.nickname.trim() || null,
          phone: this.form.phone.trim() || null,
          email: this.form.email.trim() || null,
          specialties,
          certifications,
          experienceYears: Number(this.form.experienceYears || 0),
          hourlyRate: Number(this.form.hourlyRate || 0),
          bio: this.form.bio.trim() || null
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('trainer.toastUpdated'));
            this.loadTrainers();
          },
          error: (err) => this.toast.error(this.i18n.t('notification.updateFailed'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    } else {
      this.gymApi
        .createTrainer({
          code: this.form.code.trim(),
          fullName: this.form.fullName.trim(),
          nickname: this.form.nickname.trim() || undefined,
          phone: this.form.phone.trim() || undefined,
          email: this.form.email.trim() || undefined,
          specialties,
          certifications,
          experienceYears: Number(this.form.experienceYears || 0),
          hourlyRate: Number(this.form.hourlyRate || 0),
          bio: this.form.bio.trim() || undefined
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('trainer.toastCreated'));
            this.loadTrainers();
          },
          error: (err) => this.toast.error(this.i18n.t('trainer.toastCreateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    }
  }

  cycleStatus(t: TrainerDto): void {
    const order: TrainerStatus[] = ['ACTIVE', 'ON_LEAVE', 'INACTIVE'];
    const next = order[(order.indexOf(t.status) + 1) % order.length];
    this.gymApi.updateTrainerStatus(t.id, next).subscribe({
      next: () => {
        this.toast.success(this.i18n.t('trainer.toastStatusChanged'), `${t.fullName} → ${this.statusLabel(next)}`);
        this.loadTrainers();
      },
      error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  viewSchedules(t: TrainerDto): void {
    this.selectedTrainer.set(t);
    this.schedulesModalOpen.set(true);
    this.loadingSchedules.set(true);
    this.gymApi
      .getTrainerSchedules(t.id)
      .pipe(finalize(() => this.loadingSchedules.set(false)))
      .subscribe({
        next: (list) => this.trainerSchedules.set(list || []),
        error: () => this.toast.error(this.i18n.t('trainer.toastScheduleError'))
      });
  }

  askDelete(t: TrainerDto): void {
    this.deletingTrainer.set(t);
    this.deleteDialogOpen.set(true);
  }

  confirmDelete(): void {
    const target = this.deletingTrainer();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .deleteTrainer(target.id)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.deleteDialogOpen.set(false);
          this.toast.success(this.i18n.t('trainer.toastDeleted'));
          this.loadTrainers();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.deleteFailed'), err?.error?.message || this.i18n.t('notification.deleteFailed'))
      });
  }

  statusLabel(s: TrainerStatus): string {
    if (s === 'ACTIVE') return this.i18n.t('trainer.statusActive');
    if (s === 'ON_LEAVE') return this.i18n.t('trainer.statusOnLeave');
    return this.i18n.t('trainer.statusInactive');
  }

  statusClass(s: TrainerStatus): string {
    if (s === 'ACTIVE') return 'gp-badge-success';
    if (s === 'ON_LEAVE') return 'gp-badge-warning';
    return 'gp-badge-neutral';
  }

  formatDateTime(iso: string): string {
    return this.i18n.formatDateTime(iso);
  }

  formatTime(iso: string): string {
    return this.i18n.formatTime(iso);
  }
}
