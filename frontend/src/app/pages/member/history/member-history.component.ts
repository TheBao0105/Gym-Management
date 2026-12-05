import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { GymApiService } from '../../../core/services/gym-api.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { BookingDto, BookingStatus } from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-member-history',
  standalone: true,
  imports: [CommonModule, RouterLink, PaginationComponent, ConfirmDialogComponent],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">Lịch tập của tôi</h1>
          <p class="gp-page-subtitle">Theo dõi các lớp đã đặt, lịch sử tham gia hoặc hủy lịch trước 2 tiếng</p>
        </div>
        <a routerLink="/portal/booking" class="btn btn-primary">+ Đặt lớp mới</a>
      </div>

      <!-- Status Tabs -->
      <div class="gp-tabs" style="margin-bottom: 18px;">
        <button type="button" class="gp-tab" [class.active]="statusFilter() === ''" (click)="filterBy('')">Tất cả</button>
        <button type="button" class="gp-tab" [class.active]="statusFilter() === 'BOOKED'" (click)="filterBy('BOOKED')">Sắp tới</button>
        <button type="button" class="gp-tab" [class.active]="statusFilter() === 'COMPLETED'" (click)="filterBy('COMPLETED')">Đã tham gia</button>
        <button type="button" class="gp-tab" [class.active]="statusFilter() === 'CANCELLED'" (click)="filterBy('CANCELLED')">Đã hủy</button>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>Đang tải lịch sử đặt lớp...</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>Không thể tải lịch sử đặt lớp</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadBookings()">Thử lại</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && bookings().length === 0">
        <h3>Chưa có lượt đặt lịch nào</h3>
        <p>Khám phá các lớp Yoga, Boxing, HIIT đang mở để giữ chỗ ngay.</p>
        <a routerLink="/portal/booking" class="btn btn-primary" style="margin-top:8px;">Đặt lịch tập</a>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && bookings().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>Mã đặt chỗ</th>
                <th>Lớp học</th>
                <th>Phòng & HLV</th>
                <th>Thời gian</th>
                <th>Trạng thái</th>
                <th class="text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let b of bookings()">
                <td class="mono">{{ b.bookingCode }}</td>
                <td>
                  <div class="gp-cell-title">{{ b.scheduleTitle }}</div>
                  <div class="gp-cell-sub" *ngIf="b.cancelReason">Lý do hủy: {{ b.cancelReason }}</div>
                </td>
                <td>
                  <div>{{ b.roomName }}</div>
                  <div class="gp-cell-sub">{{ b.trainerName || 'GymPro Coach' }}</div>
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
                  <button
                    type="button"
                    class="btn btn-danger btn-sm"
                    *ngIf="b.status === 'BOOKED'"
                    (click)="askCancel(b)"
                  >
                    Hủy lịch
                  </button>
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

      <app-confirm-dialog
        [open]="cancelDialogOpen()"
        title="Hủy đặt lịch lớp"
        [message]="'Bạn muốn hủy lớp ' + (cancellingBooking()?.scheduleTitle || '') + '? Lưu ý: Chỉ hỗ trợ hủy trước giờ tập ít nhất 2 tiếng.'"
        confirmText="Xác nhận hủy"
        variant="danger"
        [showReasonInput]="true"
        reasonLabel="Lý do hủy (tùy chọn)"
        [loading]="submitting()"
        (cancelled)="cancelDialogOpen.set(false)"
        (confirmed)="confirmCancel($event)"
      ></app-confirm-dialog>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .text-right { text-align: right; }
  `]
})
export class MemberHistoryComponent implements OnInit {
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
