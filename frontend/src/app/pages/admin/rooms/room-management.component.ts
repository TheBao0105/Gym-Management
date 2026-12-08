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
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'room.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'room.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" (click)="openCreateModal()">
          {{ 'room.addBtn' | t }}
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
              [placeholder]="'room.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 170px;" [(ngModel)]="roomTypeFilter" (change)="search()">
            <option value="">{{ 'room.allTypes' | t }}</option>
            <option value="GYM_FLOOR">GYM_FLOOR</option>
            <option value="YOGA">YOGA</option>
            <option value="BOXING">BOXING</option>
            <option value="CYCLING">CYCLING</option>
            <option value="SAUNA">SAUNA</option>
            <option value="PT_VIP">PT_VIP</option>
            <option value="OTHER">OTHER</option>
          </select>
          <select class="gp-select" style="width: 170px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="ACTIVE">{{ 'room.statusActiveOpt' | t }}</option>
            <option value="MAINTENANCE">{{ 'room.statusMaintenanceOpt' | t }}</option>
            <option value="INACTIVE">{{ 'room.statusInactiveOpt' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'room.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'room.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadRooms()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && rooms().length === 0">
        <h3>{{ 'room.emptyTitle' | t }}</h3>
        <p>{{ 'room.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && rooms().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'room.colCode' | t }}</th>
                <th>{{ 'room.colName' | t }}</th>
                <th>{{ 'room.colType' | t }}</th>
                <th>{{ 'room.colCapacity' | t }}</th>
                <th>{{ 'room.colEquipment' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let r of rooms()">
                <td class="mono">{{ r.code }}</td>
                <td>
                  <div class="gp-cell-title">{{ r.name }}</div>
                  <div class="gp-cell-sub">{{ r.description || '—' }}</div>
                </td>
                <td><span class="gp-badge gp-badge-neutral">{{ r.roomType || 'OTHER' }}</span></td>
                <td class="tabular-nums">{{ r.capacity }} {{ 'common.people' | t }}</td>
                <td>
                  <div class="tabular-nums">{{ 'room.equipmentCountUnit' | t: { count: r.equipmentCount ?? 0 } }}</div>
                  <div class="gp-cell-sub" *ngIf="r.equipmentHighlights.length">
                    {{ r.equipmentHighlights.join(', ') }}
                  </div>
                </td>
                <td>
                  <span class="gp-badge" [ngClass]="statusClass(r.status)">
                    {{ statusLabel(r.status) }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions">
                    <button type="button" class="btn btn-secondary btn-sm" (click)="openEditModal(r)">{{ 'common.edit' | t }}</button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="cycleStatus(r)">{{ 'common.changeStatus' | t }}</button>
                    <button
                      type="button"
                      class="btn btn-danger btn-sm"
                      *ngIf="auth.isAdmin()"
                      (click)="askDelete(r)"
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
      <div class="gp-modal-backdrop" *ngIf="modalOpen()" (click)="closeModal()">
        <div class="gp-modal gp-modal-lg" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ (editingRoom() ? 'room.editModalTitle' : 'room.createModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModal()">✕</button>
          </div>
          <form (ngSubmit)="saveRoom()">
            <div class="gp-modal-body">
              <div class="gp-modal-form-grid">
              <div class="gp-field" *ngIf="!editingRoom()">
                <label class="gp-label">{{ 'room.codeLabel' | t }}</label>
                <input type="text" class="gp-input mono" [(ngModel)]="form.code" name="code" placeholder="RM-YOGA-01" required />
              </div>

              <div class="gp-field" [class.gp-col-span-2]="!!editingRoom()">
                <label class="gp-label">{{ 'room.nameLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.name" name="name" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'room.typeLabel' | t }}</label>
                <select class="gp-select" [(ngModel)]="form.roomType" name="roomType">
                  <option value="GYM_FLOOR">GYM_FLOOR</option>
                  <option value="YOGA">YOGA</option>
                  <option value="BOXING">BOXING</option>
                  <option value="CYCLING">CYCLING</option>
                  <option value="SAUNA">SAUNA</option>
                  <option value="PT_VIP">PT_VIP</option>
                  <option value="OTHER">OTHER</option>
                </select>
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'room.maxCapacityLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.capacity" name="capacity" min="1" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'room.equipmentCountLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.equipmentCount" name="equipmentCount" min="0" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'room.highlightsLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="highlightsText" name="highlightsText" [placeholder]="'room.highlightsPlaceholder' | t" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'room.descLabel' | t }}</label>
                <textarea class="gp-textarea" rows="2" [(ngModel)]="form.description" name="description"></textarea>
              </div>
              </div>
            </div>
            <div class="gp-modal-footer">
              <button type="button" class="btn btn-secondary" (click)="closeModal()">{{ 'common.cancel' | t }}</button>
              <button type="submit" class="btn btn-primary" [disabled]="submitting()">
                {{ (submitting() ? 'common.saving' : (editingRoom() ? 'common.saveChanges' : 'room.createSubmit')) | t }}
              </button>
            </div>
          </form>
        </div>
      </div>

      <app-confirm-dialog
        [open]="deleteDialogOpen()"
        [title]="'room.deleteTitle' | t"
        [message]="'room.deleteMessage' | t: { name: deletingRoom()?.name || '' }"
        [confirmText]="'room.deleteConfirm' | t"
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
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; flex-wrap: wrap; }
    .text-right { text-align: right; }
    .gp-modal-lg { max-width: 640px; }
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
