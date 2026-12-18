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
  templateUrl: './schedule-management.component.html',
  styleUrl: './schedule-management.component.scss'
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
