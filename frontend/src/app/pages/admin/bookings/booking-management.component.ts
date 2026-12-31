import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { FormsModule } from '@angular/forms';
import { collectPages, GymApiService, hasBookingConfiguration, slotChanged, watchGymChanges, toLocalIsoDateTime } from '../../../core/services/gym-api.service';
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
import { finalize, map, Subscription, timer } from 'rxjs';

@Component({
  selector: 'app-booking-management',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './booking-management.component.html'
})
export class BookingManagementComponent implements OnInit, OnDestroy {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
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
  statusFilter: BookingStatus | 'ATTENDANCE' | '' = '';

  modalOpen = signal(false);
  readonly bookingTime = timer(0, 1000).pipe(map(() => new Date()));
  formMemberId: number | null = null;
  formScheduleId: number | null = null;
  formNotes = '';

  cancelDialogOpen = signal(false);
  cancellingBooking = signal<BookingDto | null>(null);
  private request?: Subscription;
  private slotRequest?: Subscription;

  constructor() {
    watchGymChanges(() => {
      if ((this.request && !this.request.closed) || this.cancelDialogOpen() || this.submitting()) return false;
      if (this.modalOpen()) this.loadOpenSchedules();
      return this.loadBookings(true);
    });
  }

  ngOnInit(): void {
    this.loadBookings();
  }

  loadBookings(quiet = false): void {
    this.request?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.request = this.gymApi
      .getBookings({
        keyword: this.keyword.trim() || undefined,
        status: this.statusFilter === 'ATTENDANCE' ? undefined : this.statusFilter || undefined,
        awaitingAttendance: this.statusFilter === 'ATTENDANCE',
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
    collectPages(page => this.gymApi.getMembers({ status: 'ACTIVE', page, size: 100 })).subscribe({
      next: rows => this.members.set(rows.filter(m => m.eligible !== false)),
      error: () => this.toast.error(this.i18n.t('booking.errorFallback'))
    });
    this.openSchedules.set([]);
    this.formMemberId = null;
    this.formScheduleId = null;
    this.formNotes = '';
    this.modalOpen.set(true);
    this.loadOpenSchedules();
  }

  private loadOpenSchedules(): void {
    this.slotRequest?.unsubscribe();
    const fromTime = toLocalIsoDateTime(new Date());
    this.slotRequest = collectPages(page => this.gymApi.getSchedules({
      status: 'SCHEDULED', fromTime, page, size: 100, sortBy: 'startTime', sortDir: 'asc'
    })).subscribe({
      next: rows => {
        const selected = this.openSchedules().find(s => s.id === this.formScheduleId);
        this.openSchedules.set(rows.filter(hasBookingConfiguration));
        if (!selected) return;
        const latest = this.openSchedules().find(s => s.id === selected.id);
        if (!latest || slotChanged(selected, latest)) {
          this.formScheduleId = null;
          this.toast.warning(this.i18n.t('schedule.slotChanged'));
        }
      },
      error: () => this.toast.error(this.i18n.t('schedule.errorFallback'))
    });
  }

  ngOnDestroy(): void {
    this.request?.unsubscribe();
    this.slotRequest?.unsubscribe();
  }

  closeModal(): void {
    if (this.submitting()) return;
    this.slotRequest?.unsubscribe();
    this.modalOpen.set(false);
  }

  submitCreate(): void {
    if (!this.formMemberId || !this.formScheduleId) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.selectMemberAndClass'));
      return;
    }
    this.slotRequest?.unsubscribe();
    this.submitting.set(true);
    this.gymApi
      .createBooking({
        memberId: this.formMemberId,
        scheduleId: this.formScheduleId,
        notes: this.formNotes.trim() || undefined
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: booking => {
          this.modalOpen.set(false);
          this.toast.success(this.i18n.t('booking.toastCreated'),
            this.i18n.t('booking.bookedAt') + ' ' + this.i18n.formatDateTime(booking.createdAt));
          this.loadBookings();
        },
        error: (err) => this.toast.error(this.i18n.t('booking.toastCreateError'), err?.error?.message || this.i18n.t('booking.toastCreateError'))
      });
  }

  hasPassed(time: string): boolean {
    return new Date(time).getTime() <= Date.now();
  }

  markStatus(b: BookingDto, status: BookingStatus): void {
    if (status === 'COMPLETED' && !b.hasCheckOut) return;
    this.gymApi.updateBookingStatus(b.id, status).subscribe({
      next: () => {
        this.toast.success(this.i18n.t('booking.toastStatusUpdated'), `${b.bookingCode} → ${this.i18n.bookingStatus(status)}`);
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

  statusClass(s: BookingStatus): string {
    if (s === 'BOOKED') return 'gp-badge-info';
    if (s === 'COMPLETED') return 'gp-badge-success';
    if (s === 'NO_SHOW') return 'gp-badge-warning';
    return 'gp-badge-danger';
  }
}
