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
  templateUrl: './trainer-management.component.html',
  styleUrl: './trainer-management.component.scss'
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
