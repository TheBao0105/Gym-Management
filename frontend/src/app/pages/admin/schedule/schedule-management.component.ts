import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  RoomDto,
  ScheduleDto,
  ScheduleIntensity,
  ScheduleStatus,
  TrainerDto
} from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-schedule-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'schedule.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'schedule.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" (click)="openCreateModal()">
          {{ 'schedule.addBtn' | t }}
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
              [placeholder]="'schedule.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 170px;" [(ngModel)]="roomFilter" (change)="search()">
            <option [ngValue]="null">{{ 'schedule.allRooms' | t }}</option>
            <option *ngFor="let r of rooms()" [ngValue]="r.id">{{ r.name }}</option>
          </select>
          <select class="gp-select" style="width: 170px;" [(ngModel)]="trainerFilter" (change)="search()">
            <option [ngValue]="null">{{ 'schedule.allTrainers' | t }}</option>
            <option *ngFor="let t of trainers()" [ngValue]="t.id">{{ t.fullName }}</option>
          </select>
          <select class="gp-select" style="width: 165px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="SCHEDULED">{{ 'schedule.statusScheduled' | t }}</option>
            <option value="COMPLETED">{{ 'schedule.statusCompleted' | t }}</option>
            <option value="CANCELLED">{{ 'schedule.statusCancelled' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.filter' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'schedule.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'schedule.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadSchedules()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && schedules().length === 0">
        <h3>{{ 'schedule.emptyTitle' | t }}</h3>
        <p>{{ 'schedule.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && schedules().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'schedule.colClass' | t }}</th>
                <th>{{ 'schedule.colRoomTrainer' | t }}</th>
                <th>{{ 'schedule.colTime' | t }}</th>
                <th>{{ 'schedule.colCapacity' | t }}</th>
                <th>{{ 'schedule.colIntensity' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let s of schedules()">
                <td>
                  <div class="gp-cell-title">{{ s.title }}</div>
                  <div class="gp-cell-sub">{{ s.category || 'Group-X' }}</div>
                </td>
                <td>
                  <div>{{ s.roomName }}</div>
                  <div class="gp-cell-sub">{{ s.trainerName || ('common.unknownTrainer' | t) }}</div>
                </td>
                <td class="tabular-nums">
                  <div>{{ formatDate(s.startTime) }}</div>
                  <div class="gp-cell-sub">{{ formatTime(s.startTime) }} – {{ formatTime(s.endTime) }}</div>
                </td>
                <td class="tabular-nums">
                  <strong>{{ s.bookedCount }}/{{ s.capacity }}</strong>
                  <div class="gp-cell-sub">{{ 'schedule.spotsLeft' | t: { spots: s.availableSpots } }}</div>
                </td>
                <td>
                  <span class="gp-badge gp-badge-neutral">{{ s.intensity || 'MEDIUM' }}</span>
                </td>
                <td>
                  <span class="gp-badge" [ngClass]="statusClass(s.status)">
                    {{ statusLabel(s.status) }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions">
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      *ngIf="s.status === 'SCHEDULED'"
                      (click)="openEditModal(s)"
                    >
                      {{ 'common.edit' | t }}
                    </button>
                    <button
                      type="button"
                      class="btn btn-danger btn-sm"
                      *ngIf="s.status === 'SCHEDULED'"
                      (click)="askCancel(s)"
                    >
                      {{ 'schedule.cancelClassBtn' | t }}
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
      <div class="gp-modal-backdrop" *ngIf="modalOpen()" (click)="closeModal()">
        <div class="gp-modal gp-modal-lg" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ (editingSchedule() ? 'schedule.editModalTitle' : 'schedule.createModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModal()">✕</button>
          </div>
          <form (ngSubmit)="saveSchedule()">
            <div class="gp-modal-body">
              <div class="gp-alert gp-alert-danger" *ngIf="displayModalError()" style="margin-bottom:14px;">
                {{ displayModalError() }}
              </div>
              <div class="gp-modal-form-grid">
                <div class="gp-field gp-col-span-2">
                  <label class="gp-label">{{ 'schedule.classNameLabel' | t }}</label>
                  <input type="text" class="gp-input" [(ngModel)]="form.title" name="title" [placeholder]="'schedule.classNamePlaceholder' | t" required />
                </div>

                <div class="gp-field">
                  <label class="gp-label">{{ 'schedule.categoryLabel' | t }}</label>
                  <input type="text" class="gp-input" [(ngModel)]="form.category" name="category" [placeholder]="'schedule.categoryPlaceholder' | t" />
                </div>

                <div class="gp-field">
                  <label class="gp-label">{{ 'schedule.intensityLabel' | t }}</label>
                  <select class="gp-select" [(ngModel)]="form.intensity" name="intensity">
                    <option value="LOW">{{ 'schedule.intensityLow' | t }}</option>
                    <option value="MEDIUM">{{ 'schedule.intensityMedium' | t }}</option>
                    <option value="HIGH">{{ 'schedule.intensityHigh' | t }}</option>
                    <option value="EXTREME">{{ 'schedule.intensityExtreme' | t }}</option>
                  </select>
                </div>

                <div class="gp-field">
                  <label class="gp-label">{{ 'schedule.roomLabel' | t }}</label>
                  <select class="gp-select" [(ngModel)]="form.roomId" name="roomId" required>
                    <option [ngValue]="null">{{ 'schedule.selectRoomOpt' | t }}</option>
                    <option *ngFor="let r of rooms()" [ngValue]="r.id">
                      {{ r.name }} ({{ 'schedule.roomMaxCapacity' | t: { cap: r.capacity } }})
                    </option>
                  </select>
                </div>

                <div class="gp-field">
                  <label class="gp-label">{{ 'schedule.trainerLabel' | t }}</label>
                  <select class="gp-select" [(ngModel)]="form.trainerId" name="trainerId">
                    <option [ngValue]="null">{{ 'schedule.notRequiredOpt' | t }}</option>
                    <option *ngFor="let t of trainers()" [ngValue]="t.id">{{ t.fullName }}</option>
                  </select>
                </div>

                <div class="gp-field">
                  <label class="gp-label">{{ 'schedule.startTimeLabel' | t }}</label>
                  <input type="datetime-local" class="gp-input" [(ngModel)]="form.startTime" name="startTime" required />
                </div>

                <div class="gp-field">
                  <label class="gp-label">{{ 'schedule.endTimeLabel' | t }}</label>
                  <input type="datetime-local" class="gp-input" [(ngModel)]="form.endTime" name="endTime" required />
                </div>

                <div class="gp-field">
                  <label class="gp-label">{{ 'schedule.maxSpotsLabel' | t }}</label>
                  <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.capacity" name="capacity" min="1" required />
                </div>

                <div class="gp-field gp-col-span-2">
                  <label class="gp-label">{{ 'schedule.classDescLabel' | t }}</label>
                  <textarea class="gp-textarea" rows="2" [(ngModel)]="form.description" name="description"></textarea>
                </div>
              </div>
            </div>
            <div class="gp-modal-footer">
              <button type="button" class="btn btn-secondary" (click)="closeModal()">{{ 'common.cancel' | t }}</button>
              <button type="submit" class="btn btn-primary" [disabled]="submitting()">
                {{ (submitting() ? 'schedule.checkingAndSaving' : (editingSchedule() ? 'common.saveUpdate' : 'schedule.createSubmit')) | t }}
              </button>
            </div>
          </form>
        </div>
      </div>

      <app-confirm-dialog
        [open]="cancelDialogOpen()"
        [title]="'schedule.cancelDialogTitle' | t"
        [message]="'schedule.cancelDialogMsg' | t: { title: cancellingSchedule()?.title || '' }"
        [confirmText]="'schedule.cancelDialogConfirm' | t"
        variant="danger"
        [loading]="submitting()"
        (cancelled)="cancelDialogOpen.set(false)"
        (confirmed)="confirmCancel()"
      ></app-confirm-dialog>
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
    .gp-col-span-2 { grid-column: span 2; }
    @media (max-width: 640px) {
      .gp-modal-form-grid { grid-template-columns: 1fr; }
      .gp-col-span-2 { grid-column: span 1; }
    }
  `]
})
export class ScheduleManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  schedules = signal<ScheduleDto[]>([]);
  rooms = signal<RoomDto[]>([]);
  trainers = signal<TrainerDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  roomFilter: number | null = null;
  trainerFilter: number | null = null;
  statusFilter: ScheduleStatus | '' = '';

  modalOpen = signal(false);
  editingSchedule = signal<ScheduleDto | null>(null);
  modalErrorKey = signal<string | null>(null);
  modalError = signal<string | null>(null);

  cancelDialogOpen = signal(false);
  cancellingSchedule = signal<ScheduleDto | null>(null);

  form: {
    title: string;
    category: string;
    intensity: ScheduleIntensity;
    roomId: number | null;
    trainerId: number | null;
    startTime: string;
    endTime: string;
    capacity: number;
    description: string;
  } = {
    title: '',
    category: '',
    intensity: 'MEDIUM',
    roomId: null,
    trainerId: null,
    startTime: '',
    endTime: '',
    capacity: 20,
    description: ''
  };

  ngOnInit(): void {
    this.loadSchedules();
    this.gymApi.getRooms({ page: 0, size: 100 }).subscribe({
      next: (res) => this.rooms.set(res.content || [])
    });
    this.gymApi.getTrainers({ page: 0, size: 100 }).subscribe({
      next: (res) => this.trainers.set(res.content || [])
    });
  }

  loadSchedules(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getSchedules({
        keyword: this.keyword.trim() || undefined,
        roomId: this.roomFilter ?? undefined,
        trainerId: this.trainerFilter ?? undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size,
        sortBy: 'startTime',
        sortDir: 'desc'
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.schedules.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('schedule.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadSchedules();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadSchedules();
  }

  openCreateModal(): void {
    this.editingSchedule.set(null);
    this.modalErrorKey.set(null);
    this.modalError.set(null);
    const tomorrow = new Date(Date.now() + 24 * 60 * 60 * 1000);
    tomorrow.setMinutes(0, 0, 0);
    const start = this.toInputLocal(tomorrow);
    const end = this.toInputLocal(new Date(tomorrow.getTime() + 60 * 60 * 1000));
    this.form = {
      title: '',
      category: 'Group-X',
      intensity: 'MEDIUM',
      roomId: this.rooms()[0]?.id ?? null,
      trainerId: null,
      startTime: start,
      endTime: end,
      capacity: 20,
      description: ''
    };
    this.modalOpen.set(true);
  }

  openEditModal(s: ScheduleDto): void {
    this.editingSchedule.set(s);
    this.modalErrorKey.set(null);
    this.modalError.set(null);
    this.form = {
      title: s.title,
      category: s.category || '',
      intensity: s.intensity || 'MEDIUM',
      roomId: s.roomId,
      trainerId: s.trainerId,
      startTime: s.startTime.slice(0, 16),
      endTime: s.endTime.slice(0, 16),
      capacity: s.capacity,
      description: s.description || ''
    };
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) this.modalOpen.set(false);
  }

  displayModalError(): string | null {
    const key = this.modalErrorKey();
    return key ? this.i18n.t(key) : this.modalError();
  }

  saveSchedule(): void {
    this.modalErrorKey.set(null);
    this.modalError.set(null);
    if (!this.form.title.trim() || !this.form.roomId || !this.form.startTime || !this.form.endTime) {
      this.modalErrorKey.set('validation.scheduleFieldsRequired');
      return;
    }

    const startTime = this.form.startTime.length === 16 ? `${this.form.startTime}:00` : this.form.startTime;
    const endTime = this.form.endTime.length === 16 ? `${this.form.endTime}:00` : this.form.endTime;

    this.submitting.set(true);
    const editing = this.editingSchedule();
    const payload = {
      title: this.form.title.trim(),
      category: this.form.category.trim() || undefined,
      intensity: this.form.intensity,
      roomId: this.form.roomId,
      trainerId: this.form.trainerId,
      startTime,
      endTime,
      capacity: Number(this.form.capacity),
      description: this.form.description.trim() || undefined
    };

    const obs = editing
      ? this.gymApi.updateSchedule(editing.id, payload)
      : this.gymApi.createSchedule(payload);

    obs.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: () => {
        this.modalOpen.set(false);
        this.toast.success(this.i18n.t(editing ? 'schedule.toastUpdated' : 'schedule.toastCreated'));
        this.loadSchedules();
      },
      error: (err) => {
        if (err?.error?.message) {
          this.modalError.set(err.error.message);
        } else {
          this.modalErrorKey.set('schedule.conflictFallbackError');
        }
      }
    });
  }

  askCancel(s: ScheduleDto): void {
    this.cancellingSchedule.set(s);
    this.cancelDialogOpen.set(true);
  }

  confirmCancel(): void {
    const target = this.cancellingSchedule();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .cancelSchedule(target.id)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.cancelDialogOpen.set(false);
          this.toast.success(this.i18n.t('schedule.toastCancelled'));
          this.loadSchedules();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.cancelFailed'), err?.error?.message || this.i18n.t('notification.cancelFailed'))
      });
  }

  statusLabel(s: ScheduleStatus): string {
    if (s === 'SCHEDULED') return this.i18n.t('schedule.statusScheduled');
    if (s === 'COMPLETED') return this.i18n.t('schedule.statusCompleted');
    return this.i18n.t('schedule.statusCancelled');
  }

  statusClass(s: ScheduleStatus): string {
    if (s === 'SCHEDULED') return 'gp-badge-info';
    if (s === 'COMPLETED') return 'gp-badge-success';
    return 'gp-badge-danger';
  }

  formatDate(iso: string): string {
    return this.i18n.formatDate(iso);
  }

  formatTime(iso: string): string {
    return this.i18n.formatTime(iso);
  }

  private toInputLocal(d: Date): string {
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }
}
