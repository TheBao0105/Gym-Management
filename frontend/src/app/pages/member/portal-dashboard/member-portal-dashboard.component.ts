import { Component, inject, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { GymDataService } from '../../../core/services/gym-data.service';
import { AuthService } from '../../../core/services/auth.service';
import { Member } from '../../../core/models/gym.model';

@Component({
  selector: 'app-member-portal-dashboard',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    <div class="portal-dashboard">
      <!-- WELCOME HERO -->
      <section class="welcome-box">
        <div class="hero-left">
          <div class="tag-row">
            <span class="chip-active">HỘI VIÊN CHÍNH THỨC</span>
            <span class="member-id font-mono">MÃ THẺ: {{ currentMember().code }}</span>
          </div>
          <h1 class="hero-name">Xin chào, {{ currentMember().fullName }} ⚡</h1>
          <p class="hero-sub">Chào mừng bạn quay lại phòng tập! Hôm nay là một ngày tuyệt vời để bứt phá giới hạn.</p>
        </div>

        <div class="hero-actions">
          <button routerLink="/portal/my-qr" class="btn btn-primary">
            🪪 Mở Thẻ QR Check-in
          </button>
          <button routerLink="/portal/booking" class="btn btn-secondary">
            🗓️ Đặt Lịch Tập Ngay
          </button>
          <button routerLink="/portal/payment" class="btn btn-outline">
            💸 Gia Hạn / Mua Gói
          </button>
        </div>
      </section>

      <!-- 2-COL GRID: DIGITAL CARD & QUICK STATS -->
      <div class="portal-grid">
        <!-- LEFT: DIGITAL MEMBERSHIP CARD -->
        <div class="digital-member-card">
          <div class="card-glass-glow"></div>
          
          <div class="card-header">
            <div class="card-brand">
              <span class="brand-logo">⚡</span>
              <div>
                <strong>APEX ATHLETICS</strong>
                <small>DIGITAL PASS OS</small>
              </div>
            </div>
            <span class="card-badge">{{ currentMember().packageType }} PASS</span>
          </div>

          <div class="card-middle">
            <div class="member-photo-box">
              <span class="mem-avatar">{{ currentMember().avatar }}</span>
            </div>
            <div class="member-id-info">
              <h2 class="mem-name">{{ currentMember().fullName }}</h2>
              <span class="mem-code font-mono">{{ currentMember().code }}</span>
              <p class="mem-pkg">{{ currentMember().packageName }}</p>
            </div>
          </div>

          <div class="card-footer">
            <div>
              <span class="label">NGÀY HẾT HẠN</span>
              <strong class="val font-mono text-primary">{{ currentMember().expiryDate }}</strong>
            </div>
            <div>
              <span class="label">BUỔI PT CÒN LẠI</span>
              <strong class="val font-mono text-cyan">{{ currentMember().remainingPtSessions }} Buổi</strong>
            </div>
            <div class="qr-btn-wrap">
              <button routerLink="/portal/my-qr" class="btn-open-qr">Quét QR →</button>
            </div>
          </div>
        </div>

        <!-- RIGHT: FITNESS INBODY STATS -->
        <div class="panel inbody-card">
          <div class="panel-header">
            <div>
              <h3>Chỉ Số Cơ Thể InBody 770 Của Bạn</h3>
              <p class="panel-subtitle">Cập nhật lần cuối: 2 tuần trước tại Trạm Y Tế Apex</p>
            </div>
            <span class="badge badge-success">CÂN BẰNG TỐT</span>
          </div>

          <div class="inbody-stats-grid">
            <div class="ib-metric">
              <span class="ib-label">CHIỀU CAO</span>
              <strong class="ib-val">{{ currentMember().heightCm }} <small>cm</small></strong>
              <span class="ib-status">Chuẩn</span>
            </div>

            <div class="ib-metric">
              <span class="ib-label">CÂN NẶNG</span>
              <strong class="ib-val">{{ currentMember().weightKg }} <small>kg</small></strong>
              <span class="ib-status">Tối ưu</span>
            </div>

            <div class="ib-metric">
              <span class="ib-label">CHỈ SỐ BMI</span>
              <strong class="ib-val text-primary">{{ currentMember().bmi }}</strong>
              <span class="ib-status text-primary">Lý tưởng</span>
            </div>

            <div class="ib-metric">
              <span class="ib-label">TỶ LỆ MỠ CƠ THỂ</span>
              <strong class="ib-val text-cyan">{{ currentMember().bodyFatPct }}%</strong>
              <span class="ib-status text-cyan">Fit Athletic</span>
            </div>
          </div>

          <div class="workout-streak-bar">
            <div class="streak-icon">🔥</div>
            <div class="streak-text">
              <strong>Chuỗi 14 ngày chuyên cần liên tiếp!</strong>
              <p>Bạn đã đốt cháy ước tính 6.450 kcal trong tháng này. Hãy tiếp tục duy trì!</p>
            </div>
          </div>
        </div>
      </div>

      <!-- UPCOMING BOOKINGS & RECENT WORKOUTS -->
      <div class="split-rows">
        <!-- MY UPCOMING BOOKINGS -->
        <div class="panel">
          <div class="panel-header">
            <h3>Lịch Tập & Lớp Học Sắp Diễn Ra Của Bạn</h3>
            <button routerLink="/portal/booking" class="btn btn-outline btn-sm">+ Đặt thêm buổi mới</button>
          </div>

          <div class="bookings-list">
            <div *ngFor="let b of myBookings()" class="booking-row">
              <div class="b-time">
                <strong class="font-mono text-primary">{{ b.sessionDate }}</strong>
                <span>{{ b.timeSlot }}</span>
              </div>
              <div class="b-info">
                <strong>{{ b.type === 'PT_SESSION' ? ('Buổi tập cùng ' + b.trainerName) : b.className }}</strong>
                <small>{{ b.notes || 'Tại Apex Flagship Q.1' }}</small>
              </div>
              <div class="b-status">
                <span class="badge" [ngClass]="b.status === 'CONFIRMED' ? 'badge-success' : 'badge-warning'">
                  {{ b.status === 'CONFIRMED' ? 'Đã xác nhận' : 'Chờ duyệt' }}
                </span>
              </div>
            </div>

            <div *ngIf="myBookings().length === 0" class="no-data">
              <p>Bạn chưa có lịch hẹn tập nào sắp tới.</p>
              <button routerLink="/portal/booking" class="btn btn-primary btn-sm">Đặt lịch ngay</button>
            </div>
          </div>
        </div>

        <!-- RECENT WORKOUT TIMELINE PREVIEW -->
        <div class="panel">
          <div class="panel-header">
            <h3>Nhật Ký Tập Luyện Vừa Hoàn Thành</h3>
            <button routerLink="/portal/history" class="btn btn-outline btn-sm">Xem tất cả lịch sử</button>
          </div>

          <div class="logs-list">
            <div *ngFor="let log of myLogs().slice(0, 3)" class="log-item">
              <div class="log-date font-mono">{{ log.date }}</div>
              <div class="log-content">
                <strong>{{ log.sessionType }}</strong>
                <p>Thời lượng: {{ log.durationMinutes }} phút • Đốt cháy: <strong class="text-amber">{{ log.caloriesBurned }} kcal</strong></p>
                <div class="log-exercises">
                  <span *ngFor="let ex of log.exercises" class="ex-pill">{{ ex.name }} ({{ ex.sets }} hiệp)</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .portal-dashboard {
      display: flex;
      flex-direction: column;
      gap: 24px;
    }

    .welcome-box {
      background: linear-gradient(135deg, #0b1326 0%, #131b2e 100%);
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 18px;
      padding: 26px 30px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 20px;
    }
    .tag-row {
      display: flex;
      align-items: center;
      gap: 10px;
      margin-bottom: 8px;
    }
    .chip-active {
      background: rgba(34, 197, 94, 0.15);
      color: #22c55e;
      font-size: 0.72rem;
      font-weight: 800;
      padding: 3px 8px;
      border-radius: 4px;
    }
    .member-id {
      font-size: 0.75rem;
      color: #94a3b8;
    }
    .hero-name {
      font-size: 1.6rem;
      margin-bottom: 4px;
    }
    .hero-sub {
      font-size: 0.88rem;
      color: #94a3b8;
    }
    .hero-actions {
      display: flex;
      gap: 10px;
      flex-wrap: wrap;
    }

    /* Portal Grid */
    .portal-grid {
      display: grid;
      grid-template-columns: 1fr 1.3fr;
      gap: 20px;
    }
    @media (max-width: 1024px) {
      .portal-grid {
        grid-template-columns: 1fr;
      }
    }

    /* Digital Card */
    .digital-member-card {
      background: linear-gradient(135deg, #0f1c30 0%, #060e20 100%);
      border: 1px solid rgba(34, 197, 94, 0.35);
      border-radius: 20px;
      padding: 24px;
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      min-height: 250px;
      box-shadow: 0 15px 35px rgba(0, 0, 0, 0.6);
      position: relative;
      overflow: hidden;
    }
    .card-glass-glow {
      position: absolute;
      top: -50px;
      right: -50px;
      width: 150px;
      height: 150px;
      background: radial-gradient(circle, rgba(34, 197, 94, 0.25) 0%, transparent 70%);
      border-radius: 50%;
    }
    .card-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .card-brand {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .brand-logo {
      font-size: 1.4rem;
    }
    .card-brand strong {
      display: block;
      font-size: 0.95rem;
      letter-spacing: 0.06em;
      color: #22c55e;
    }
    .card-brand small {
      font-size: 0.65rem;
      color: #94a3b8;
      letter-spacing: 0.1em;
    }
    .card-badge {
      font-size: 0.7rem;
      font-weight: 800;
      background: #22c55e;
      color: #060e20;
      padding: 4px 10px;
      border-radius: 6px;
    }

    .card-middle {
      display: flex;
      align-items: center;
      gap: 16px;
      margin: 16px 0;
    }
    .mem-avatar {
      width: 52px;
      height: 52px;
      border-radius: 14px;
      background: rgba(34, 197, 94, 0.2);
      color: #22c55e;
      font-weight: 800;
      font-size: 1.3rem;
      display: flex;
      align-items: center;
      justify-content: center;
      border: 1px solid rgba(34, 197, 94, 0.4);
    }
    .mem-name {
      font-size: 1.25rem;
      margin-bottom: 2px;
    }
    .mem-code {
      font-size: 0.8rem;
      color: #06b6d4;
    }
    .mem-pkg {
      font-size: 0.78rem;
      color: #94a3b8;
    }

    .card-footer {
      display: flex;
      align-items: center;
      justify-content: space-between;
      border-top: 1px solid rgba(255, 255, 255, 0.08);
      padding-top: 14px;
    }
    .card-footer .label {
      display: block;
      font-size: 0.65rem;
      color: #64748b;
      font-weight: 700;
      margin-bottom: 2px;
    }
    .card-footer .val {
      font-size: 0.92rem;
    }
    .btn-open-qr {
      background: rgba(34, 197, 94, 0.2);
      border: 1px solid #22c55e;
      color: #22c55e;
      font-weight: 700;
      font-size: 0.78rem;
      padding: 6px 12px;
      border-radius: 8px;
      cursor: pointer;
      transition: all 0.2s;
    }
    .btn-open-qr:hover {
      background: #22c55e;
      color: #060e20;
    }

    /* Inbody Stats */
    .inbody-stats-grid {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 12px;
      margin-bottom: 16px;
    }
    @media (max-width: 600px) {
      .inbody-stats-grid {
        grid-template-columns: repeat(2, 1fr);
      }
    }
    .ib-metric {
      background: #131b2e;
      padding: 12px;
      border-radius: 10px;
      border: 1px solid rgba(255, 255, 255, 0.06);
    }
    .ib-label {
      display: block;
      font-size: 0.65rem;
      color: #64748b;
      font-weight: 700;
      margin-bottom: 4px;
    }
    .ib-val {
      font-size: 1.3rem;
      display: block;
      margin-bottom: 2px;
    }
    .ib-val small {
      font-size: 0.75rem;
      color: #94a3b8;
    }
    .ib-status {
      font-size: 0.7rem;
      color: #94a3b8;
      font-weight: 600;
    }

    .workout-streak-bar {
      display: flex;
      align-items: center;
      gap: 14px;
      background: rgba(245, 158, 11, 0.1);
      border: 1px solid rgba(245, 158, 11, 0.25);
      padding: 12px 16px;
      border-radius: 10px;
    }
    .streak-icon {
      font-size: 1.8rem;
    }
    .streak-text strong {
      display: block;
      font-size: 0.88rem;
      color: #f59e0b;
    }
    .streak-text p {
      font-size: 0.78rem;
      color: #cbd5e1;
    }

    /* Split rows */
    .split-rows {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 20px;
    }
    @media (max-width: 1024px) {
      .split-rows {
        grid-template-columns: 1fr;
      }
    }

    .booking-row {
      display: flex;
      align-items: center;
      gap: 16px;
      padding: 12px 14px;
      background: #131b2e;
      border-radius: 10px;
      margin-bottom: 10px;
    }
    .b-time {
      display: flex;
      flex-direction: column;
      width: 90px;
    }
    .b-time strong { font-size: 0.85rem; }
    .b-time span { font-size: 0.72rem; color: #94a3b8; }
    .b-info { flex: 1; }
    .b-info strong { display: block; font-size: 0.88rem; }
    .b-info small { font-size: 0.75rem; color: #94a3b8; }

    .no-data {
      text-align: center;
      padding: 30px;
      color: #64748b;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 10px;
    }

    .log-item {
      display: flex;
      gap: 16px;
      padding: 12px 0;
      border-bottom: 1px solid rgba(255, 255, 255, 0.06);
    }
    .log-item:last-child { border-bottom: none; }
    .log-date {
      color: #22c55e;
      font-size: 0.82rem;
      width: 85px;
    }
    .log-content { flex: 1; }
    .log-content strong { display: block; font-size: 0.88rem; margin-bottom: 2px; }
    .log-content p { font-size: 0.75rem; color: #94a3b8; margin-bottom: 6px; }
    .log-exercises { display: flex; flex-wrap: wrap; gap: 6px; }
    .ex-pill {
      font-size: 0.7rem;
      background: #131b2e;
      color: #cbd5e1;
      padding: 2px 6px;
      border-radius: 4px;
    }
  `]
})
export class MemberPortalDashboardComponent {
  gymData = inject(GymDataService);
  auth = inject(AuthService);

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

  myLogs = computed(() => {
    const mem = this.currentMember();
    if (!mem) return [];
    return this.gymData.getMemberWorkoutLogs(mem.id);
  });
}
