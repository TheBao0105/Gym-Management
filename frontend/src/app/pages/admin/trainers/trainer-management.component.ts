import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  TrainerDto,
  TrainerLevel,
  TrainerScheduleItemDto,
  TrainerStatus
} from '../../../core/models/api.models';
import { finalize, Subscription } from 'rxjs';

const DEFAULT_TRAINER_FORM = {
  code: '',
  fullName: '',
  nickname: '',
  phone: '',
  email: '',
  trainerLevel: 'STANDARD' as TrainerLevel,
  experienceYears: 2,
  bio: ''
};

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

  form = { ...DEFAULT_TRAINER_FORM };
  specialtiesText = '';
  certificationsText = '';

  constructor() {
    watchGymChanges(() => {
      const trainer = this.selectedTrainer();
      if (trainer && this.schedulesModalOpen()) {
        if (this.loadingSchedules()) return false;
        this.viewSchedules(trainer, true);
        return;
      }
      if (this.listRequest && !this.listRequest.closed) return false;
      if (this.submitting() || this.modalOpen() || this.deleteDialogOpen()) return false;
      return this.loadTrainers(true);
    });
  }

  ngOnInit(): void {
    this.loadTrainers();
  }

  private listRequest?: Subscription;

  loadTrainers(quiet = false): void {
    this.listRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.listRequest = this.gymApi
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
    this.form = { ...DEFAULT_TRAINER_FORM };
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
      trainerLevel: t.trainerLevel ?? 'STANDARD',
      experienceYears: t.experienceYears ?? 0,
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

    const details = {
      fullName: this.form.fullName.trim(),
      nickname: this.form.nickname.trim() || undefined,
      phone: this.form.phone.trim() || undefined,
      email: this.form.email.trim() || undefined,
      specialties: this.specialtiesText.split(',').map(s => s.trim()).filter(Boolean),
      certifications: this.certificationsText.split(',').map(s => s.trim()).filter(Boolean),
      trainerLevel: this.form.trainerLevel,
      experienceYears: Number(this.form.experienceYears || 0),
      bio: this.form.bio.trim() || undefined
    };

    this.submitting.set(true);
    const editing = this.editingTrainer();
    const request = editing
      ? this.gymApi.updateTrainer(editing.id, {
          ...details,
          nickname: details.nickname ?? null,
          phone: details.phone ?? null,
          email: details.email ?? null,
          bio: details.bio ?? null
        })
      : this.gymApi.createTrainer({ code: this.form.code.trim(), ...details });

    request.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: () => {
        this.modalOpen.set(false);
        this.toast.success(this.i18n.t(editing ? 'trainer.toastUpdated' : 'trainer.toastCreated'));
        this.loadTrainers();
      },
      error: err => this.toast.error(
        this.i18n.t(editing ? 'notification.updateFailed' : 'trainer.toastCreateError'),
        err?.error?.message || this.i18n.t('notification.checkDataRetry')
      )
    });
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

  viewSchedules(t: TrainerDto, quiet = false): void {
    this.selectedTrainer.set(t);
    this.schedulesModalOpen.set(true);
    if (!quiet) this.loadingSchedules.set(true);
    this.gymApi
      .getTrainerSchedules(t.id)
      .pipe(finalize(() => this.loadingSchedules.set(false)))
      .subscribe({
        next: list => {
          if (this.selectedTrainer()?.id === t.id) this.trainerSchedules.set(list || []);
        },
        error: () => {
          if (!quiet) this.toast.error(this.i18n.t('trainer.toastScheduleError'));
        }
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
}
