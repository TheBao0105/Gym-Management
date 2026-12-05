import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { GymApiService } from '../../../core/services/gym-api.service';
import { ToastService } from '../../../core/services/toast.service';
import { ScheduleDto, ScheduleIntensity } from '../../../core/models/api.models';
import { finalize } from 'rxjs';

interface DayPill {
  isoDate: string;
  dayName: string;
  dateLabel: string;
}

@Component({
  selector: 'app-member-booking',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">Đặt lịch lớp tập</h1>
          <p class="gp-page-subtitle">Chọn ngày và lớp Group-X phù hợp để giữ chỗ trước giờ học</p>
        </div>
        <a routerLink="/portal/history" class="btn btn-secondary">Xem lịch đã đặt</a>
      </div>

      <!-- 7-Day Selector Pills -->
      <div class="gp-day-pills">
        <button
          type="button"
          class="gp-day-pill"
          [class.active]="selectedDate() === ''"
          (click)="selectDate('')"
        >
          <span class="gp-day-name">Tất cả</span>
          <span class="gp-day-num">7 ngày tới</span>
        </button>

        <button
          *ngFor="let d of next7Days"
          type="button"
          class="gp-day-pill"
          [class.active]="selectedDate() === d.isoDate"
          (click)="selectDate(d.isoDate)"
        >
          <span class="gp-day-name">{{ d.dayName }}</span>
          <span class="gp-day-num tabular-nums">{{ d.dateLabel }}</span>
        </button>
      </div>

      <!-- Search Filter -->
      <div class="gp-card gp-card-pad" style="margin-bottom: 18px;">
        <div class="gp-toolbar">
          <div class="gp-search-box">
            <input
              type="text"
              class="gp-input"
              [(ngModel)]="keyword"
              (keyup.enter)="loadSchedules()"
              placeholder="Tìm tên lớp, bộ môn (Yoga, HIIT, Boxing...)"
            />
          </div>
          <button type="button" class="btn btn-secondary" (click)="loadSchedules()">Tìm lớp</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>Đang tải lịch lớp...</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>Không thể tải lịch lớp</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadSchedules()">Thử lại</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && filteredSchedules().length === 0">
        <h3>Không có lớp học nào trong khoảng thời gian này</h3>
        <p>Thử chọn ngày khác hoặc xóa từ khóa tìm kiếm.</p>
      </div>

      <!-- Schedule Cards Grid -->
      <div class="gp-class-grid" *ngIf="!loading() && !error() && filteredSchedules().length > 0">
        <div class="gp-card gp-class-card" *ngFor="let s of filteredSchedules()">
          <div class="gp-class-top">
            <span class="gp-badge gp-badge-info">{{ s.category || 'Group-X' }}</span>
            <span class="gp-badge" [ngClass]="intensityBadge(s.intensity)">
              {{ s.intensity || 'MEDIUM' }}
            </span>
          </div>

          <h3 class="gp-class-title">{{ s.title }}</h3>
          <p class="gp-class-desc" *ngIf="s.description">{{ s.description }}</p>

          <div class="gp-class-meta">
            <div>📅 <strong class="tabular-nums">{{ formatDate(s.startTime) }}</strong> · <span class="tabular-nums">{{ formatTime(s.startTime) }} – {{ formatTime(s.endTime) }}</span></div>
            <div>📍 {{ s.roomName }}</div>
            <div>🏋️ HLV: {{ s.trainerName || 'Huấn luyện viên GymPro' }}</div>
          </div>

          <div class="gp-class-footer">
            <span
              class="gp-spots-pill tabular-nums"
              [class.spots-low]="s.availableSpots > 0 && s.availableSpots <= 3"
              [class.spots-full]="s.availableSpots <= 0"
            >
              {{ s.availableSpots > 0 ? 'Còn ' + s.availableSpots + '/' + s.capacity + ' chỗ' : 'Đã hết chỗ' }}
            </span>

            <button
              type="button"
              class="btn btn-primary btn-sm"
              [disabled]="s.availableSpots <= 0"
              (click)="openConfirm(s)"
            >
              {{ s.availableSpots > 0 ? 'Đặt chỗ' : 'Hết chỗ' }}
            </button>
          </div>
        </div>
      </div>

      <!-- ME-04 Booking Confirmation Modal -->
      <div class="gp-modal-backdrop" *ngIf="confirmTarget()" (click)="closeConfirm()">
        <div class="gp-modal" style="max-width:460px;" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>Xác nhận đặt lịch lớp</h3>
            <button type="button" class="gp-modal-close" (click)="closeConfirm()">✕</button>
          </div>
          <div class="gp-modal-body" *ngIf="confirmTarget() as s">
            <div class="gp-confirm-summary">
              <h4>{{ s.title }}</h4>
              <div>Thời gian: <strong class="tabular-nums">{{ formatDate(s.startTime) }} · {{ formatTime(s.startTime) }} – {{ formatTime(s.endTime) }}</strong></div>
              <div>Phòng tập: <strong>{{ s.roomName }}</strong></div>
              <div>Huấn luyện viên: <strong>{{ s.trainerName || 'GymPro Coach' }}</strong></div>
            </div>

            <div class="gp-field" style="margin-top:14px;">
              <label class="gp-label">Ghi chú cho huấn luyện viên (tùy chọn)</label>
              <textarea class="gp-textarea" rows="2" [(ngModel)]="bookingNotes" name="bookingNotes" placeholder="VD: Người mới tập lần đầu..."></textarea>
            </div>

            <p class="gp-policy-note">
              Lưu ý: Bạn có thể hủy đặt lịch miễn phí trước giờ bắt đầu tối thiểu 2 tiếng.
            </p>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeConfirm()" [disabled]="submitting()">Hủy</button>
            <button type="button" class="btn btn-primary" (click)="submitBooking()" [disabled]="submitting()">
              {{ submitting() ? 'Đang đặt lịch...' : 'Xác nhận đặt lịch' }}
            </button>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .gp-day-pills {
      display: flex;
      gap: 8px;
      overflow-x: auto;
      padding-bottom: 6px;
      margin-bottom: 14px;
    }
    .gp-day-pill {
      display: flex;
      flex-direction: column;
      align-items: center;
      min-width: 84px;
      padding: 10px 14px;
      border-radius: 12px;
      border: 1px solid var(--gp-border);
      background: #ffffff;
      cursor: pointer;
      transition: all 0.15s ease;
    }
    .gp-day-pill:hover {
      border-color: var(--gp-primary);
    }
    .gp-day-pill.active {
      background: #2563eb;
      border-color: #2563eb;
      color: #ffffff;
    }
    .gp-day-name { font-size: 0.75rem; font-weight: 600; opacity: 0.85; }
    .gp-day-num { font-size: 0.875rem; font-weight: 700; margin-top: 2px; }
    .gp-class-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
      gap: 16px;
    }
    .gp-class-card {
      padding: 20px;
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
    .gp-class-top {
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .gp-class-title {
      font-size: 1.0625rem;
      font-weight: 700;
      color: var(--gp-heading);
    }
    .gp-class-desc {
      font-size: 0.8125rem;
      color: var(--gp-muted);
      line-height: 1.45;
    }
    .gp-class-meta {
      display: flex;
      flex-direction: column;
      gap: 5px;
      font-size: 0.8125rem;
      color: var(--gp-text);
      padding: 10px 12px;
      border-radius: 10px;
      background: #f8fafc;
      border: 1px solid #f1f5f9;
    }
    .gp-class-footer {
      margin-top: auto;
      padding-top: 8px;
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .gp-spots-pill {
      font-size: 0.8125rem;
      font-weight: 600;
      color: #15803d;
    }
    .gp-spots-pill.spots-low { color: #b45309; }
    .gp-spots-pill.spots-full { color: #b91c1c; }
    .gp-confirm-summary {
      background: #f8fafc;
      border: 1px solid var(--gp-border);
      border-radius: 10px;
      padding: 14px;
      display: flex;
      flex-direction: column;
      gap: 6px;
      font-size: 0.875rem;
    }
    .gp-confirm-summary h4 {
      font-size: 1rem;
      font-weight: 700;
      color: var(--gp-heading);
      margin-bottom: 4px;
    }
    .gp-policy-note {
      margin-top: 12px;
      font-size: 0.78rem;
      color: var(--gp-muted);
    }
  `]
})
export class MemberBookingComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  private readonly toast = inject(ToastService);

  schedules = signal<ScheduleDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  selectedDate = signal('');
  keyword = '';
  confirmTarget = signal<ScheduleDto | null>(null);
  bookingNotes = '';

  readonly next7Days: DayPill[] = this.buildNext7Days();

  filteredSchedules = computed(() => {
    const day = this.selectedDate();
    const list = this.schedules();
    if (!day) return list;
    return list.filter((s) => s.startTime.startsWith(day));
  });

  ngOnInit(): void {
    this.loadSchedules();
  }

  loadSchedules(): void {
    this.loading.set(true);
    this.error.set(null);
    const nowIso = this.toLocalIsoDateTime(new Date());
    this.gymApi
      .getSchedules({
        keyword: this.keyword.trim() || undefined,
        status: 'SCHEDULED',
        fromTime: nowIso,
        page: 0,
        size: 100,
        sortBy: 'startTime',
        sortDir: 'asc'
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => this.schedules.set(res.content || []),
        error: (err) => this.error.set(err?.error?.message || 'Không thể tải danh sách lớp học.')
      });
  }

  selectDate(isoDate: string): void {
    this.selectedDate.set(isoDate);
  }

  openConfirm(s: ScheduleDto): void {
    this.confirmTarget.set(s);
    this.bookingNotes = '';
  }

  closeConfirm(): void {
    if (!this.submitting()) this.confirmTarget.set(null);
  }

  submitBooking(): void {
    const target = this.confirmTarget();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .createBooking({
        scheduleId: target.id,
        notes: this.bookingNotes.trim() || undefined
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.confirmTarget.set(null);
          this.toast.success('Đặt lịch thành công', `Bạn đã giữ chỗ lớp ${target.title}.`);
          this.loadSchedules();
        },
        error: (err) => {
          this.toast.error('Không thể đặt lịch', err?.error?.message || 'Kiểm tra gói tập hoặc chỗ trống.');
        }
      });
  }

  intensityBadge(i: ScheduleIntensity | null): string {
    if (i === 'EXTREME' || i === 'HIGH') return 'gp-badge-warning';
    return 'gp-badge-neutral';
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

  toLocalIsoDateTime(d: Date = new Date()): string {
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
  }

  private buildNext7Days(): DayPill[] {
    const days: DayPill[] = [];
    const weekdays = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];
    for (let i = 0; i < 7; i++) {
      const d = new Date();
      d.setDate(d.getDate() + i);
      const yyyy = d.getFullYear();
      const mm = String(d.getMonth() + 1).padStart(2, '0');
      const dd = String(d.getDate()).padStart(2, '0');
      days.push({
        isoDate: `${yyyy}-${mm}-${dd}`,
        dayName: i === 0 ? 'Hôm nay' : weekdays[d.getDay()],
        dateLabel: `${dd}/${mm}`
      });
    }
    return days;
  }
}
