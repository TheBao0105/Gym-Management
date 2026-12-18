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
  templateUrl: './booking-management.component.html',
  styleUrl: './booking-management.component.scss'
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
