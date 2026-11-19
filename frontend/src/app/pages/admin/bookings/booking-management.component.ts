import { Component, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { Booking } from '../../../core/models/gym.model';

@Component({
  selector: 'app-booking-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="bookings-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Đặt Lịch Tập (Classes & PT)</h2>
          <p class="subtitle">Duyệt yêu cầu tập cùng Huấn luyện viên cá nhân và lớp tập nhóm của hội viên</p>
        </div>
        <div class="header-stats">
          <span class="stat-pill pending">Chờ duyệt: {{ countPending() }}</span>
          <span class="stat-pill confirmed">Đã duyệt: {{ countConfirmed() }}</span>
        </div>
      </div>

      <!-- FILTERS -->
      <div class="filter-bar">
        <div class="type-tabs">
          <button [class.active]="typeFilter() === 'ALL'" (click)="typeFilter.set('ALL')">Tất cả</button>
          <button [class.active]="typeFilter() === 'PT_SESSION'" (click)="typeFilter.set('PT_SESSION')">Huấn luyện viên PT 1-1</button>
          <button [class.active]="typeFilter() === 'CLASS'" (click)="typeFilter.set('CLASS')">Lớp Tập Nhóm</button>
        </div>

        <div class="status-select">
          <select [(ngModel)]="statusFilter" class="form-control">
            <option value="ALL">Tất cả trạng thái</option>
            <option value="PENDING">Chờ phê duyệt</option>
            <option value="CONFIRMED">Đã xác nhận</option>
            <option value="COMPLETED">Đã hoàn thành</option>
            <option value="CANCELLED">Đã hủy</option>
          </select>
        </div>
      </div>

      <!-- BOOKINGS TABLE -->
      <div class="data-table-container">
        <table class="data-table">
          <thead>
            <tr>
              <th>MÃ ĐẶT LỊCH</th>
              <th>HỘI VIÊN</th>
              <th>LOẠI BUỔI TẬP</th>
              <th>HLV / LỚP HỌC</th>
              <th>NGÀY TẬP</th>
              <th>KHUNG GIỜ</th>
              <th>TRẠNG THÁI</th>
              <th style="text-align: right;">THAO TÁC DUYỆT</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngFor="let b of filteredBookings()">
              <td><span class="font-mono text-cyan">{{ b.bookingCode }}</span></td>
              <td>
                <div class="member-info">
                  <strong>{{ b.memberName }}</strong>
                  <small class="font-mono">{{ b.memberPhone }}</small>
                </div>
              </td>
              <td>
                <span class="type-pill" [class.pt-pill]="b.type === 'PT_SESSION'">
                  {{ b.type === 'PT_SESSION' ? '🏋️ PT 1-1' : '👥 Lớp Nhóm' }}
                </span>
              </td>
              <td>
                <strong>{{ b.type === 'PT_SESSION' ? b.trainerName : b.className }}</strong>
                <div *ngIf="b.notes" class="booking-note">{{ b.notes }}</div>
              </td>
              <td class="font-mono">{{ b.sessionDate }}</td>
              <td class="font-mono text-primary">{{ b.timeSlot }}</td>
              <td>
                <span 
                  class="badge"
                  [ngClass]="{
                    'badge-warning': b.status === 'PENDING',
                    'badge-success': b.status === 'CONFIRMED',
                    'badge-info': b.status === 'COMPLETED',
                    'badge-danger': b.status === 'CANCELLED'
                  }"
                >
                  {{ getStatusText(b.status) }}
                </span>
              </td>
              <td style="text-align: right;">
                <div class="actions">
                  <button 
                    *ngIf="b.status === 'PENDING'" 
                    class="btn btn-primary btn-sm"
                    (click)="updateStatus(b.id, 'CONFIRMED')"
                    title="Phê duyệt"
                  >
                    ✓ Duyệt
                  </button>
                  <button 
                    *ngIf="b.status === 'CONFIRMED'" 
                    class="btn btn-secondary btn-sm"
                    (click)="updateStatus(b.id, 'COMPLETED')"
                    title="Xác nhận hoàn thành"
                  >
                    Đã xong
                  </button>
                  <button 
                    *ngIf="b.status !== 'CANCELLED' && b.status !== 'COMPLETED'" 
                    class="btn btn-danger btn-sm"
                    (click)="updateStatus(b.id, 'CANCELLED')"
                    title="Hủy lịch"
                  >
                    Hủy
                  </button>
                </div>
              </td>
            </tr>
            <tr *ngIf="filteredBookings().length === 0">
              <td colspan="8" style="text-align: center; padding: 40px; color: #64748b;">
                Không có lịch hẹn nào khớp với bộ lọc.
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  `,
  styles: [`
    .bookings-page {
      display: flex;
      flex-direction: column;
      gap: 20px;
    }
    .page-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 16px;
    }
    .subtitle {
      font-size: 0.85rem;
      color: #94a3b8;
    }
    .header-stats {
      display: flex;
      gap: 10px;
    }
    .stat-pill {
      font-size: 0.78rem;
      font-weight: 700;
      padding: 6px 14px;
      border-radius: 9999px;
    }
    .stat-pill.pending { background: rgba(245, 158, 11, 0.15); color: #f59e0b; border: 1px solid rgba(245, 158, 11, 0.3); }
    .stat-pill.confirmed { background: rgba(34, 197, 94, 0.15); color: #22c55e; border: 1px solid rgba(34, 197, 94, 0.3); }

    .filter-bar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 16px;
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 12px;
      padding: 12px 16px;
    }
    .type-tabs {
      display: flex;
      gap: 6px;
      background: #131b2e;
      padding: 4px;
      border-radius: 8px;
    }
    .type-tabs button {
      background: transparent;
      border: none;
      color: #94a3b8;
      padding: 6px 14px;
      border-radius: 6px;
      font-size: 0.78rem;
      font-weight: 700;
      cursor: pointer;
    }
    .type-tabs button.active {
      background: #22c55e;
      color: #060e20;
    }

    .member-info strong {
      display: block;
      font-size: 0.85rem;
    }
    .member-info small {
      font-size: 0.72rem;
      color: #64748b;
    }

    .type-pill {
      display: inline-block;
      padding: 3px 8px;
      border-radius: 6px;
      font-size: 0.72rem;
      font-weight: 700;
      background: #131b2e;
      color: #94a3b8;
      border: 1px solid rgba(255, 255, 255, 0.08);
    }
    .type-pill.pt-pill {
      background: rgba(6, 182, 212, 0.15);
      color: #06b6d4;
      border-color: rgba(6, 182, 212, 0.3);
    }

    .booking-note {
      font-size: 0.72rem;
      color: #94a3b8;
      font-style: italic;
      margin-top: 2px;
    }

    .actions {
      display: flex;
      justify-content: flex-end;
      gap: 6px;
    }
  `]
})
export class BookingManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  typeFilter = signal<'ALL' | 'CLASS' | 'PT_SESSION'>('ALL');
  statusFilter = 'ALL';

  countPending = computed(() => this.gymData.bookings().filter(b => b.status === 'PENDING').length);
  countConfirmed = computed(() => this.gymData.bookings().filter(b => b.status === 'CONFIRMED').length);

  filteredBookings = computed(() => {
    let list = this.gymData.bookings();

    if (this.typeFilter() !== 'ALL') {
      list = list.filter(b => b.type === this.typeFilter());
    }

    if (this.statusFilter !== 'ALL') {
      list = list.filter(b => b.status === this.statusFilter);
    }

    return list;
  });

  updateStatus(id: string, status: Booking['status']) {
    this.gymData.updateBookingStatus(id, status);
    this.toast.success('Cập nhật thành công', `Lịch đặt đã chuyển sang trạng thái: ${this.getStatusText(status)}`);
  }

  getStatusText(status: Booking['status']): string {
    switch (status) {
      case 'PENDING': return 'Chờ duyệt';
      case 'CONFIRMED': return 'Đã xác nhận';
      case 'COMPLETED': return 'Hoàn thành';
      case 'CANCELLED': return 'Đã hủy';
    }
  }
}
