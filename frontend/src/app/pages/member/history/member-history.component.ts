import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { BookingDto, BookingStatus } from '../../../core/models/api.models';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { finalize, Subscription } from 'rxjs';

@Component({
  selector: 'app-member-history',
  standalone: true,
  imports: [CommonModule, RouterLink, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './member-history.component.html'
})
export class MemberHistoryComponent implements OnInit, OnDestroy {
  private request?: Subscription;
  readonly i18n = inject(I18nService);
  private readonly gymApi = inject(GymApiService);
  private readonly toast = inject(ToastService);

  bookings = signal<BookingDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  statusFilter = signal<BookingStatus | ''>('');
  cancelDialogOpen = signal(false);
  cancellingBooking = signal<BookingDto | null>(null);

  ended(b: BookingDto): boolean {
    return new Date(b.endTime).getTime() <= Date.now();
  }

  bookingKey(_index: number, booking: {id: number}): number { return booking.id; }

  constructor() {
    watchGymChanges(() => {
      if (this.loading() || this.submitting() || this.cancelDialogOpen()) return false;
      return this.loadBookings(true);
    });
  }

  ngOnInit(): void {
    this.loadBookings();
  }

  filterBy(status: BookingStatus | ''): void {
    this.statusFilter.set(status);
    this.page.set(0);
    this.loadBookings();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadBookings();
  }

  ngOnDestroy(): void {
    this.request?.unsubscribe();
  }

  loadBookings(quiet = false): void {
    this.request?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.request = this.gymApi
      .getMyBookings({
        status: this.statusFilter() || undefined,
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
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('bookHistory.failedToLoadBookings'))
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
          this.toast.success(this.i18n.t('bookHistory.bookingCancelled'));
          this.loadBookings();
        },
        error: (err) => {
          this.cancelDialogOpen.set(false);
          this.toast.error(this.i18n.t('bookHistory.unableToCancel'), err?.error?.message || this.i18n.t('bookHistory.theTwoHourCancellationDeadlineHa'));
        }
      });
  }

  statusLabel(s: BookingStatus): string {
    if (s === 'BOOKED') return this.i18n.t('bookHistory.booked');
    if (s === 'COMPLETED') return this.i18n.t('bookHistory.completed');
    if (s === 'NO_SHOW') return this.i18n.t('bookHistory.absent');
    return this.i18n.t('bookHistory.cancelled');
  }

  statusClass(s: BookingStatus): string {
    if (s === 'BOOKED') return 'gp-badge-info';
    if (s === 'COMPLETED') return 'gp-badge-success';
    if (s === 'NO_SHOW') return 'gp-badge-warning';
    return 'gp-badge-danger';
  }
}
