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
import { RoomDto, RoomStatus, RoomType } from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-room-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './room-management.component.html',
  styleUrl: './room-management.component.scss'
})
export class RoomManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  rooms = signal<RoomDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  roomTypeFilter: RoomType | '' = '';
  statusFilter: RoomStatus | '' = '';

  modalOpen = signal(false);
  editingRoom = signal<RoomDto | null>(null);
  deleteDialogOpen = signal(false);
  deletingRoom = signal<RoomDto | null>(null);

  form: {
    code: string;
    name: string;
    roomType: RoomType;
    capacity: number;
    equipmentCount: number;
    description: string;
  } = {
    code: '',
    name: '',
    roomType: 'YOGA',
    capacity: 20,
    equipmentCount: 0,
    description: ''
  };
  highlightsText = '';

  ngOnInit(): void {
    this.loadRooms();
  }

  loadRooms(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getRooms({
        keyword: this.keyword.trim() || undefined,
        roomType: this.roomTypeFilter || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.rooms.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('room.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadRooms();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadRooms();
  }

  openCreateModal(): void {
    this.editingRoom.set(null);
    this.form = { code: '', name: '', roomType: 'YOGA', capacity: 20, equipmentCount: 0, description: '' };
    this.highlightsText = '';
    this.modalOpen.set(true);
  }

  openEditModal(r: RoomDto): void {
    this.editingRoom.set(r);
    this.form = {
      code: r.code,
      name: r.name,
      roomType: r.roomType || 'OTHER',
      capacity: r.capacity,
      equipmentCount: r.equipmentCount ?? 0,
      description: r.description || ''
    };
    this.highlightsText = (r.equipmentHighlights || []).join(', ');
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) this.modalOpen.set(false);
  }

  saveRoom(): void {
    if (!this.form.name.trim() || (!this.editingRoom() && !this.form.code.trim())) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.roomCodeAndNameRequired'));
      return;
    }
    const highlights = this.highlightsText.split(',').map((s) => s.trim()).filter(Boolean);
    this.submitting.set(true);
    const editing = this.editingRoom();
    if (editing) {
      this.gymApi
        .updateRoom(editing.id, {
          name: this.form.name.trim(),
          roomType: this.form.roomType,
          capacity: Number(this.form.capacity),
          equipmentCount: Number(this.form.equipmentCount || 0),
          equipmentHighlights: highlights,
          description: this.form.description.trim() || null
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('room.toastUpdated'));
            this.loadRooms();
          },
          error: (err) => this.toast.error(this.i18n.t('notification.updateFailed'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    } else {
      this.gymApi
        .createRoom({
          code: this.form.code.trim(),
          name: this.form.name.trim(),
          roomType: this.form.roomType,
          capacity: Number(this.form.capacity),
          equipmentCount: Number(this.form.equipmentCount || 0),
          equipmentHighlights: highlights,
          description: this.form.description.trim() || undefined
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('room.toastCreated'));
            this.loadRooms();
          },
          error: (err) => this.toast.error(this.i18n.t('room.toastCreateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    }
  }

  cycleStatus(r: RoomDto): void {
    const order: RoomStatus[] = ['ACTIVE', 'MAINTENANCE', 'INACTIVE'];
    const next = order[(order.indexOf(r.status) + 1) % order.length];
    this.gymApi.updateRoomStatus(r.id, next).subscribe({
      next: () => {
        this.toast.success(this.i18n.t('room.toastStatusChanged'), `${r.name} → ${this.statusLabel(next)}`);
        this.loadRooms();
      },
      error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  askDelete(r: RoomDto): void {
    this.deletingRoom.set(r);
    this.deleteDialogOpen.set(true);
  }

  confirmDelete(): void {
    const target = this.deletingRoom();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .deleteRoom(target.id)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.deleteDialogOpen.set(false);
          this.toast.success(this.i18n.t('room.toastDeleted'));
          this.loadRooms();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.deleteFailed'), err?.error?.message || this.i18n.t('notification.deleteFailed'))
      });
  }

  statusLabel(s: RoomStatus): string {
    if (s === 'ACTIVE') return this.i18n.t('room.statusActive');
    if (s === 'MAINTENANCE') return this.i18n.t('room.statusMaintenance');
    return this.i18n.t('room.statusInactive');
  }

  statusClass(s: RoomStatus): string {
    if (s === 'ACTIVE') return 'gp-badge-success';
    if (s === 'MAINTENANCE') return 'gp-badge-warning';
    return 'gp-badge-neutral';
  }
}
