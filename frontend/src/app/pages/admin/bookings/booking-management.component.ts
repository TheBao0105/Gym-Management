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
  BookingDto,
  BookingStatus,
  MemberDto,
  ScheduleDto
} from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-booking-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'booking.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'booking.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" (click)="openCreateModal()">
          {{ 'booking.addBtn' | t }}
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
              [placeholder]="'booking.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 180px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="BOOKED">{{ 'booking.statusBookedOpt' | t }}</option>
            <option value="COMPLETED">{{ 'booking.statusCompletedOpt' | t }}</option>
            <option value="NO_SHOW">{{ 'booking.statusNoShowOpt' | t }}</option>
            <option value="CANCELLED">{{ 'booking.statusCancelledOpt' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'booking.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'booking.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadBookings()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && bookings().length === 0">
        <h3>{{ 'booking.emptyTitle' | t }}</h3>
        <p>{{ 'booking.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && bookings().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'booking.colCode' | t }}</th>
                <th>{{ 'booking.colMember' | t }}</th>
                <th>{{ 'booking.colClassRoom' | t }}</th>
                <th>{{ 'booking.colTime' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let b of bookings()">
                <td class="mono">{{ b.bookingCode }}</td>
                <td>
                  <div class="gp-cell-title">{{ b.memberName }}</div>
                  <div class="gp-cell-sub mono">{{ b.memberCode }}</div>
                </td>
                <td>
                  <div class="gp-cell-title">{{ b.scheduleTitle }}</div>
                  <div class="gp-cell-sub">{{ b.roomName }} · {{ b.trainerName || ('common.unknownTrainer' | t) }}</div>
                </td>
                <td class="tabular-nums">
                  <div>{{ formatDate(b.startTime) }}</div>
                  <div class="gp-cell-sub">{{ formatTime(b.startTime) }} – {{ formatTime(b.endTime) }}</div>
                </td>
                <td>
                  <span class="gp-badge" [ngClass]="statusClass(b.status)">
                    {{ statusLabel(b.status) }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions" *ngIf="b.status === 'BOOKED'">
                    <button type="button" class="btn btn-secondary btn-sm" (click)="markStatus(b, 'COMPLETED')">
                      {{ 'booking.attendedBtn' | t }}
                    </button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="markStatus(b, 'NO_SHOW')">
                      {{ 'booking.noShowBtn' | t }}
                    </button>
                    <button type="button" class="btn btn-danger btn-sm" (click)="askCancel(b)">
                      {{ 'common.cancel' | t }}
                    </button>
                  </div>
                  <span *ngIf="b.status !== 'BOOKED'" class="gp-cell-sub">—</span>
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

      <!-- Create Booking Modal -->
      <div class="gp-modal-backdrop" *ngIf="modalOpen()" (click)="closeModal()">
        <div class="gp-modal" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'booking.createModalTitle' | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModal()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <div class="gp-field">
              <label class="gp-label">{{ 'membership.memberLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="formMemberId" name="formMemberId">
                <option [ngValue]="null">{{ 'membership.selectMemberOpt' | t }}</option>
                <option *ngFor="let m of members()" [ngValue]="m.id">
                  {{ m.memberCode }} — {{ m.fullName }}
                </option>
              </select>
            </div>

            <div class="gp-field">
              <label class="gp-label">{{ 'booking.openClassLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="formScheduleId" name="formScheduleId">
                <option [ngValue]="null">{{ 'booking.selectClassOpt' | t }}</option>
                <option *ngFor="let s of openSchedules()" [ngValue]="s.id">
                  {{ s.title }} ({{ formatDate(s.startTime) }} {{ formatTime(s.startTime) }} · {{ 'booking.spotsRemainingOpt' | t: { spots: s.availableSpots } }})
                </option>
              </select>
            </div>

            <div class="gp-field">
              <label class="gp-label">{{ 'common.notes' | t }}</label>
              <textarea class="gp-textarea" rows="2" [(ngModel)]="formNotes" name="formNotes"></textarea>
            </div>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModal()">{{ 'common.cancel' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="submitCreate()" [disabled]="submitting()">
              {{ (submitting() ? 'booking.submittingBtn' : 'booking.confirmCreateBtn') | t }}
            </button>
          </div>
        </div>
      </div>

      <app-confirm-dialog
        [open]="cancelDialogOpen()"
        [title]="'booking.cancelDialogTitle' | t"
        [message]="'booking.cancelDialogMsg' | t: { code: cancellingBooking()?.bookingCode || '', member: cancellingBooking()?.memberName || '' }"
        [confirmText]="'common.confirmCancel' | t"
        variant="danger"
        [showReasonInput]="true"
        [reasonLabel]="'payment.cancelReasonLabel' | t"
        [loading]="submitting()"
        (cancelled)="cancelDialogOpen.set(false)"
        (confirmed)="confirmCancel($event)"
      ></app-confirm-dialog>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; flex-wrap: wrap; }
    .text-right { text-align: right; }
  `]
})
export class BookingManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  bookings = signal<BookingDto[]>([]);
  members = signal<MemberDto[]>([]);
  openSchedules = signal<ScheduleDto[]>([]);

  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  statusFilter: BookingStatus | '' = '';

  modalOpen = signal(false);
  formMemberId: number | null = null;
  formScheduleId: number | null = null;
  formNotes = '';

  cancelDialogOpen = signal(false);
  cancellingBooking = signal<BookingDto | null>(null);

  ngOnInit(): void {
    this.loadBookings();
    this.gymApi.getMembers({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({
      next: (res) => this.members.set(res.content || [])
    });
    this.gymApi.getSchedules({ status: 'SCHEDULED', page: 0, size: 100 }).subscribe({
      next: (res) => this.openSchedules.set(res.content || [])
    });
  }

  loadBookings(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getBookings({
        keyword: this.keyword.trim() || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.bookings.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('booking.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadBookings();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadBookings();
  }

  openCreateModal(): void {
    this.formMemberId = null;
    this.formScheduleId = null;
    this.formNotes = '';
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) this.modalOpen.set(false);
  }

  submitCreate(): void {
    if (!this.formMemberId || !this.formScheduleId) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.selectMemberAndClass'));
      return;
    }
    this.submitting.set(true);
    this.gymApi
      .createBooking({
        memberId: this.formMemberId,
        scheduleId: this.formScheduleId,
        notes: this.formNotes.trim() || undefined
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.modalOpen.set(false);
          this.toast.success(this.i18n.t('booking.toastCreated'));
          this.loadBookings();
        },
        error: (err) => this.toast.error(this.i18n.t('booking.toastCreateError'), err?.error?.message || this.i18n.t('booking.toastCreateError'))
      });
  }

  markStatus(b: BookingDto, status: BookingStatus): void {
    this.gymApi.updateBookingStatus(b.id, status).subscribe({
      next: () => {
        this.toast.success(this.i18n.t('booking.toastStatusUpdated'), `${b.bookingCode} → ${this.statusLabel(status)}`);
        this.loadBookings();
      },
      error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  askCancel(b: BookingDto): void {
    this.cancellingBooking.set(b);
    this.cancelDialogOpen.set(true);
  }

  confirmCancel(reason: string): void {
    const target = this.cancellingBooking();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .cancelBooking(target.id, reason || undefined)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.cancelDialogOpen.set(false);
          this.toast.success(this.i18n.t('booking.toastCancelled'));
          this.loadBookings();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.cancelFailed'), err?.error?.message || this.i18n.t('notification.cancelFailed'))
      });
  }

  statusLabel(s: BookingStatus): string {
    if (s === 'BOOKED') return this.i18n.t('booking.statusBooked');
    if (s === 'COMPLETED') return this.i18n.t('booking.statusCompleted');
    if (s === 'NO_SHOW') return this.i18n.t('booking.statusNoShow');
    return this.i18n.t('booking.statusCancelled');
  }

  statusClass(s: BookingStatus): string {
    if (s === 'BOOKED') return 'gp-badge-info';
    if (s === 'COMPLETED') return 'gp-badge-success';
    if (s === 'NO_SHOW') return 'gp-badge-warning';
    return 'gp-badge-danger';
  }

  formatDate(iso: string): string {
    return this.i18n.formatDate(iso);
  }

  formatTime(iso: string): string {
    return this.i18n.formatTime(iso);
  }
}
