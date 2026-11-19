import { Component, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';
import { WorkoutClass, Trainer, Booking } from '../../../core/models/gym.model';

@Component({
  selector: 'app-member-booking',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="booking-page">
      <div class="page-header">
        <div>
          <h2>Đặt Lịch Tập Luyện (Classes & PT)</h2>
          <p class="subtitle">Đăng ký lớp tập nhóm Group-X hoặc đặt lịch tập 1-1 cùng Huấn luyện viên cá nhân</p>
        </div>
      </div>

      <!-- MAIN TABS -->
      <div class="main-tabs">
        <button [class.active]="activeTab() === 'CLASSES'" (click)="activeTab.set('CLASSES')">
          👥 Lớp Tập Nhóm (Group-X)
        </button>
        <button [class.active]="activeTab() === 'PT'" (click)="activeTab.set('PT')">
          🏋️ Đặt Huấn Luyện Viên PT 1-1
        </button>
        <button [class.active]="activeTab() === 'MY_BOOKINGS'" (click)="activeTab.set('MY_BOOKINGS')">
          🗓️ Lịch Đã Đặt Của Tôi ({{ myBookings().length }})
        </button>
      </div>

      <!-- TAB 1: GROUP CLASSES -->
      <div *ngIf="activeTab() === 'CLASSES'" class="classes-tab">
        <div class="classes-grid">
          <div *ngFor="let cls of gymData.classes()" class="class-card">
            <div class="c-header">
              <span class="c-cat">{{ cls.category }}</span>
              <span class="c-day">{{ cls.dayOfWeek }}</span>
            </div>

            <h3 class="c-title">{{ cls.title }}</h3>
            <p class="c-desc">{{ cls.description }}</p>

            <div class="c-info-grid">
              <div>
                <span>THỜI GIAN:</span>
                <strong class="font-mono text-primary">{{ cls.startTime }} - {{ cls.endTime }}</strong>
              </div>
              <div>
                <span>PHÒNG TẬP:</span>
                <strong>{{ cls.roomName }}</strong>
              </div>
              <div>
                <span>HUẤN LUYỆN VIÊN:</span>
                <strong class="text-cyan">{{ cls.trainerName }}</strong>
              </div>
              <div>
                <span>CHỖ CÒN LẠI:</span>
                <strong [class.text-red]="cls.currentParticipants >= cls.maxParticipants">
                  {{ cls.maxParticipants - cls.currentParticipants }} / {{ cls.maxParticipants }}
                </strong>
              </div>
            </div>

            <div class="c-footer">
              <button 
                class="btn btn-primary btn-book"
                [disabled]="cls.currentParticipants >= cls.maxParticipants"
                (click)="bookClass(cls)"
              >
                {{ cls.currentParticipants >= cls.maxParticipants ? 'ĐÃ HẾT CHỖ' : 'Đăng Ký Tham Gia Ngay' }}
              </button>
            </div>
          </div>
        </div>
      </div>

      <!-- TAB 2: PT 1-1 BOOKING FORM -->
      <div *ngIf="activeTab() === 'PT'" class="pt-tab">
        <div class="pt-booking-container">
          <div class="pt-form-box">
            <h3>Đặt Lịch Hẹn Cùng Huấn Luyện Viên Cá Nhân</h3>
            <p class="pt-form-sub">Buổi tập 1 kèm 1 trong 60 phút được thiết kế giáo án riêng</p>

            <form (ngSubmit)="submitPtBooking()" class="pt-form">
              <div class="form-group">
                <label class="form-label">Chọn Huấn luyện viên *</label>
                <div class="trainers-picker">
                  <div 
                    *ngFor="let t of gymData.trainers()" 
                    class="tr-pick-card"
                    [class.selected]="selectedTrainerId === t.id"
                    (click)="selectedTrainerId = t.id"
                  >
                    <div class="tr-avatar">{{ t.avatar }}</div>
                    <div class="tr-meta">
                      <strong>{{ t.fullName }} ({{ t.nickname }})</strong>
                      <small>{{ t.specialty[0] }} • ★ {{ t.rating }}</small>
                    </div>
                  </div>
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Chọn ngày tập luyện *</label>
                  <input type="date" class="form-control font-mono" [(ngModel)]="ptDate" name="ptDate" required />
                </div>

                <div class="form-group">
                  <label class="form-label">Chọn khung giờ *</label>
                  <select class="form-control font-mono" [(ngModel)]="ptTimeSlot" name="ptTimeSlot">
                    <option value="07:00 - 08:00">07:00 - 08:00 (Sáng sớm)</option>
                    <option value="09:00 - 10:00">09:00 - 10:00</option>
                    <option value="15:00 - 16:00">15:00 - 16:00</option>
                    <option value="17:00 - 18:00">17:00 - 18:00 (Giờ vàng)</option>
                    <option value="18:30 - 19:30">18:30 - 19:30 (Cao điểm)</option>
                    <option value="20:00 - 21:00">20:00 - 21:00 (Buổi tối)</option>
                  </select>
                </div>
              </div>

              <div class="form-group">
                <label class="form-label">Mục tiêu buổi tập hoặc nhóm cơ ưu tiên</label>
                <input 
                  type="text" 
                  class="form-control" 
                  [(ngModel)]="ptNotes" 
                  name="ptNotes" 
                  placeholder="ví dụ: Tập ngực trên và xô lưng, kiểm tra form Deadlift..." 
                />
              </div>

              <button type="submit" class="btn btn-primary btn-submit-pt">
                Xác Nhận Đặt Lịch Hẹn PT →
              </button>
            </form>
          </div>
        </div>
      </div>

      <!-- TAB 3: MY BOOKINGS LIST -->
      <div *ngIf="activeTab() === 'MY_BOOKINGS'" class="my-bookings-tab">
        <div class="data-table-container">
          <table class="data-table">
            <thead>
              <tr>
                <th>MÃ ĐẶT CHỖ</th>
                <th>LOẠI BUỔI TẬP</th>
                <th>TÊN LỚP / HUẤN LUYỆN VIÊN</th>
                <th>NGÀY TẬP</th>
                <th>KHUNG GIỜ</th>
                <th>TRẠNG THÁI</th>
                <th style="text-align: right;">THAO TÁC</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let b of myBookings()">
                <td><span class="font-mono text-cyan">{{ b.bookingCode }}</span></td>
                <td>
                  <span class="badge" [ngClass]="b.type === 'PT_SESSION' ? 'badge-info' : 'badge-purple'">
                    {{ b.type === 'PT_SESSION' ? '🏋️ PT 1-1' : '👥 Lớp Nhóm' }}
                  </span>
                </td>
                <td>
                  <strong>{{ b.type === 'PT_SESSION' ? b.trainerName : b.className }}</strong>
                  <div *ngIf="b.notes" style="font-size: 0.72rem; color: #94a3b8;">{{ b.notes }}</div>
                </td>
                <td class="font-mono">{{ b.sessionDate }}</td>
                <td class="font-mono text-primary">{{ b.timeSlot }}</td>
                <td>
                  <span 
                    class="badge"
                    [ngClass]="{
                      'badge-success': b.status === 'CONFIRMED',
                      'badge-warning': b.status === 'PENDING',
                      'badge-info': b.status === 'COMPLETED',
                      'badge-danger': b.status === 'CANCELLED'
                    }"
                  >
                    {{ b.status === 'CONFIRMED' ? 'Đã xác nhận' : (b.status === 'PENDING' ? 'Chờ duyệt' : b.status) }}
                  </span>
                </td>
                <td style="text-align: right;">
                  <button 
                    *ngIf="b.status !== 'CANCELLED' && b.status !== 'COMPLETED'" 
                    class="btn btn-danger btn-sm"
                    (click)="cancelBooking(b.id)"
                  >
                    Hủy lịch
                  </button>
                </td>
              </tr>
              <tr *ngIf="myBookings().length === 0">
                <td colspan="7" style="text-align: center; padding: 40px; color: #64748b;">
                  Bạn chưa có lịch hẹn tập nào. Hãy chọn tab "Lớp Tập Nhóm" hoặc "Huấn Luyện Viên PT" để đặt!
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .booking-page {
      display: flex;
      flex-direction: column;
      gap: 20px;
    }
    .page-header h2 { font-size: 1.5rem; }
    .subtitle { font-size: 0.85rem; color: #94a3b8; }

    .main-tabs {
      display: flex;
      gap: 8px;
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      padding: 6px;
      border-radius: 12px;
    }
    .main-tabs button {
      flex: 1;
      padding: 10px 16px;
      background: transparent;
      border: none;
      color: #94a3b8;
      font-size: 0.88rem;
      font-weight: 700;
      border-radius: 8px;
      cursor: pointer;
      transition: all 0.2s;
    }
    .main-tabs button.active {
      background: #22c55e;
      color: #060e20;
    }

    /* Classes */
    .classes-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
      gap: 20px;
    }
    .class-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 16px;
      padding: 20px;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .c-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .c-cat {
      font-size: 0.72rem;
      font-weight: 800;
      background: rgba(34, 197, 94, 0.15);
      color: #22c55e;
      padding: 3px 8px;
      border-radius: 4px;
    }
    .c-day {
      font-size: 0.75rem;
      color: #94a3b8;
      font-weight: 700;
    }
    .c-title { font-size: 1.15rem; }
    .c-desc { font-size: 0.8rem; color: #94a3b8; line-height: 1.4; }

    .c-info-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
      background: #131b2e;
      padding: 12px;
      border-radius: 10px;
      font-size: 0.78rem;
    }
    .c-info-grid span { display: block; font-size: 0.65rem; color: #64748b; font-weight: 700; }

    .btn-book {
      width: 100%;
      padding: 11px;
    }

    /* PT Form */
    .pt-booking-container {
      max-width: 680px;
      margin: 0 auto;
    }
    .pt-form-box {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 18px;
      padding: 28px;
    }
    .pt-form-box h3 { font-size: 1.3rem; margin-bottom: 4px; }
    .pt-form-sub { font-size: 0.82rem; color: #94a3b8; margin-bottom: 20px; }

    .trainers-picker {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
    }
    @media (max-width: 600px) {
      .trainers-picker { grid-template-columns: 1fr; }
    }
    .tr-pick-card {
      display: flex;
      align-items: center;
      gap: 12px;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 10px;
      padding: 10px 12px;
      cursor: pointer;
      transition: all 0.2s;
    }
    .tr-pick-card:hover { border-color: rgba(34, 197, 94, 0.4); }
    .tr-pick-card.selected {
      border-color: #22c55e;
      background: rgba(34, 197, 94, 0.1);
    }
    .tr-avatar {
      width: 36px;
      height: 36px;
      border-radius: 8px;
      background: #22c55e;
      color: #060e20;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.85rem;
    }
    .tr-meta strong { display: block; font-size: 0.82rem; }
    .tr-meta small { font-size: 0.7rem; color: #94a3b8; }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }

    .btn-submit-pt {
      width: 100%;
      padding: 13px;
      font-size: 0.95rem;
      margin-top: 8px;
    }
  `]
})
export class MemberBookingComponent {
  gymData = inject(GymDataService);
  auth = inject(AuthService);
  toast = inject(ToastService);

  activeTab = signal<'CLASSES' | 'PT' | 'MY_BOOKINGS'>('CLASSES');

  selectedTrainerId = 'TRN-01';
  ptDate = '2026-11-05';
  ptTimeSlot = '17:00 - 18:00';
  ptNotes = 'Tập Lưng xô & Cầu vai';

  currentMember = computed(() => {
    const usr = this.auth.currentUser();
    if (usr?.memberId) {
      return this.gymData.members().find(m => m.id === usr.memberId) || this.gymData.members()[0];
    }
    return this.gymData.members()[0];
  });

  myBookings = computed(() => {
    const mem = this.currentMember();
    if (!mem) return [];
    return this.gymData.bookings().filter(b => b.memberId === mem.id || b.memberName === mem.fullName);
  });

  bookClass(cls: WorkoutClass) {
    const mem = this.currentMember();
    if (!mem) return;

    this.gymData.createBooking({
      memberId: mem.id,
      memberName: mem.fullName,
      memberPhone: mem.phone,
      type: 'CLASS',
      classId: cls.id,
      className: cls.title,
      sessionDate: '2026-11-06',
      timeSlot: `${cls.startTime} - ${cls.endTime}`,
      status: 'CONFIRMED',
      notes: `Lớp ${cls.category} tại ${cls.roomName}`
    });

    this.toast.success('Đặt chỗ thành công!', `Bạn đã đăng ký tham gia lớp ${cls.title}!`);
    this.activeTab.set('MY_BOOKINGS');
  }

  submitPtBooking() {
    const mem = this.currentMember();
    const trainer = this.gymData.trainers().find(t => t.id === this.selectedTrainerId);
    if (!mem || !trainer) return;

    this.gymData.createBooking({
      memberId: mem.id,
      memberName: mem.fullName,
      memberPhone: mem.phone,
      type: 'PT_SESSION',
      trainerId: trainer.id,
      trainerName: `${trainer.fullName} (${trainer.nickname})`,
      sessionDate: this.ptDate,
      timeSlot: this.ptTimeSlot,
      status: 'CONFIRMED',
      notes: this.ptNotes
    });

    this.toast.success('Đặt lịch PT thành công!', `Lịch hẹn cùng ${trainer.nickname} vào ngày ${this.ptDate} (${this.ptTimeSlot}) đã được xác nhận.`);
    this.activeTab.set('MY_BOOKINGS');
  }

  cancelBooking(id: string) {
    if (confirm('Bạn có chắc muốn hủy buổi tập này?')) {
      this.gymData.updateBookingStatus(id, 'CANCELLED');
      this.toast.info('Đã hủy', 'Lịch đặt đã được hủy.');
    }
  }
}
