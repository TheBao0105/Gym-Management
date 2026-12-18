import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { GymApiService } from '../../../core/services/gym-api.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { BookingDto, BookingStatus } from '../../../core/models/api.models';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-member-history',
  standalone: true,
  imports: [CommonModule, RouterLink, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './member-history.component.html',
  styleUrl: './member-history.component.scss'
})
export class MemberHistoryComponent implements OnInit {
  readonly auth = inject(AuthService);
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

  loadBookings(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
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
        error: (err) => this.error.set(err?.error?.message || 'Không thể tải lịch đặt lớp.')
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
          this.toast.success('Đã hủy đặt lịch');
          this.loadBookings();
        },
        error: (err) => {
          this.cancelDialogOpen.set(false);
          this.toast.error('Không thể hủy lịch', err?.error?.message || 'Đã quá thời hạn hủy trước 2 giờ.');
        }
      });
  }

  statusLabel(s: BookingStatus): string {
    if (s === 'BOOKED') return 'Đã đặt';
    if (s === 'COMPLETED') return 'Hoàn thành';
    if (s === 'NO_SHOW') return 'Vắng mặt';
    return 'Đã hủy';
  }

  statusClass(s: BookingStatus): string {
    if (s === 'BOOKED') return 'gp-badge-info';
    if (s === 'COMPLETED') return 'gp-badge-success';
    if (s === 'NO_SHOW') return 'gp-badge-warning';
    return 'gp-badge-danger';
  }

  formatDate(iso: string): string {
    try {
      return new Date(iso).toLocaleDateString('vi-VN');
    } catch {
      return iso;
    }
  }

  formatTime(iso: string): string {
    try {
      return new Date(iso).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
    } catch {
      return iso;
    }
  }
}
