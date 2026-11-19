import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule, Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';

@Component({
  selector: 'app-admin-dashboard',
  standalone: true,
  imports: [CommonModule, RouterModule, FormsModule],
  template: `
    <div class="dashboard-container">
      <!-- WELCOME HERO BANNER -->
      <section class="welcome-banner">
        <div>
          <div class="badge-row">
            <span class="sub-badge">APEX FLAGSHIP Q.1</span>
            <span class="tram-id">ID TRẠM: #APX-HCM-01</span>
          </div>

          <h1 class="welcome-title">Xin chào, {{ auth.currentUser()?.fullName }} 👋</h1>
          <p class="welcome-desc">Báo cáo vận hành CLB Apex Center - Ca trực: 06:00 - 22:30</p>
        </div>

        <div class="banner-cta">
          <button routerLink="/admin/qr-checkin" class="btn btn-primary">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <rect x="3" y="3" width="6" height="6" />
              <rect x="15" y="3" width="6" height="6" />
              <rect x="3" y="15" width="6" height="6" />
              <path d="M14 14h2v2h-2zM18 18h2v2h-2zM14 18h2v2h-2z" />
            </svg>
            Quét mã Check-in tức thì
          </button>

          <button routerLink="/admin/members" class="btn btn-secondary">+ Thêm hội viên mới</button>
          <button routerLink="/admin/payments" class="btn btn-outline">+ Lập hóa đơn bán gói</button>
        </div>
      </section>

      <!-- KPI METRICS GRID -->
      <section class="kpi-grid">
        <!-- Metric 1: Currently on gym floor -->
        <div class="kpi-card">
          <div class="kpi-header">
            <span>HỘI VIÊN ĐANG TẬP</span>
            <span class="kpi-icon">🏋️</span>
          </div>
          <div class="kpi-value">84 <small>/150 người</small></div>
          <div class="progress-bar">
            <div class="fill" style="width: 56%"></div>
          </div>
          <div class="kpi-footer">
            Công suất sàn: <strong>56%</strong>
            <span class="trend-up">+8 vs 1h trước</span>
          </div>
        </div>

        <!-- Metric 2: Today Check-ins -->
        <div class="kpi-card">
          <div class="kpi-header">
            <span>CHECK-IN HÔM NAY</span>
            <span class="live-pill">Live</span>
          </div>
          <div class="kpi-value">{{ gymData.todayCheckinsCount() + 245 }} <small>lượt</small></div>
          <div class="kpi-footer">
            Mục tiêu: 320 lượt
            <span class="trend-up">+14.2% so với hôm qua</span>
          </div>
        </div>

        <!-- Metric 3: Total Revenue -->
        <div class="kpi-card">
          <div class="kpi-header">
            <span>DOANH THU ĐÃ THU</span>
            <span class="kpi-icon">💳</span>
          </div>
          <div class="kpi-value">{{ gymData.totalRevenue() | number }} <small>đ</small></div>
          <div class="kpi-footer">
            Tỷ lệ đạt kế hoạch tháng: <strong>88.5%</strong>
            <span class="trend-up">+18.5%</span>
          </div>
        </div>

        <!-- Metric 4: Expiring Members -->
        <div class="kpi-card alert-card">
          <div class="kpi-header">
            <span>GÓI SẮP HẾT HẠN (≤3 NGÀY)</span>
            <span class="warning-icon">⚠️</span>
          </div>
          <div class="kpi-value text-amber">1 <small>hội viên</small></div>
          <div class="kpi-footer">
            Trần Hoàng Nam (#APX-5412)
            <a routerLink="/admin/members" class="link-warn">XEM & GIA HẠN →</a>
          </div>
        </div>
      </section>

      <!-- 2-COLUMN DASHBOARD SPLIT -->
      <div class="split-view">
        <!-- LEFT: ANALYTICS & TIMETABLE -->
        <div class="left-col">
          <!-- HOURLY PEAK CHART -->
          <div class="panel">
            <div class="panel-header">
              <h3>Mật độ sàn tập & Giờ cao điểm hôm nay (Peak Hours)</h3>
              <div class="legend">
                <span class="legend-item"><span class="dot normal"></span> Giờ thường</span>
                <span class="legend-item"><span class="dot peak"></span> Giờ cao điểm (17:30 - 20:30)</span>
              </div>
            </div>

            <!-- Bar Chart Component -->
            <div class="bar-chart">
              <div class="bar-group"><div class="bar" style="height: 25%"></div><span>06h</span></div>
              <div class="bar-group"><div class="bar" style="height: 38%"></div><span>08h</span></div>
              <div class="bar-group"><div class="bar" style="height: 32%"></div><span>10h</span></div>
              <div class="bar-group"><div class="bar" style="height: 48%"></div><span>12h</span></div>
              <div class="bar-group"><div class="bar" style="height: 42%"></div><span>14h</span></div>
              <div class="bar-group"><div class="bar" style="height: 60%"></div><span>16h</span></div>
              <div class="bar-group current"><div class="bar highlight" style="height: 92%"></div><span>18h*</span></div>
              <div class="bar-group"><div class="bar peak-bar" style="height: 85%"></div><span>19h</span></div>
              <div class="bar-group"><div class="bar highlight" style="height: 78%"></div><span>20h</span></div>
              <div class="bar-group"><div class="bar" style="height: 30%"></div><span>21h</span></div>
            </div>

            <div class="alert-box">
              <span class="alert-icon">⚠️</span>
              <p>
                <strong>CẢNH BÁO ĐIỀU PHỐI:</strong> Khung giờ 18:00 - 19:30 dự kiến đạt 95% công suất sàn. 
                Khuyến nghị bố trí thêm 2 HLV hỗ trợ khu Free-Weights và mở thêm quạt thông gió Studio.
              </p>
            </div>
          </div>

          <!-- SCHEDULE TABLE -->
          <div class="panel">
            <div class="panel-header">
              <h3>Lịch lớp học & Huấn luyện PT đang diễn ra & sắp tới</h3>
              <div class="panel-actions">
                <button routerLink="/admin/schedule" class="btn btn-outline btn-sm">Xem toàn bộ lịch</button>
                <button routerLink="/admin/schedule" class="btn btn-primary btn-sm">+ Xếp ca mới</button>
              </div>
            </div>

            <div class="schedule-list">
              <div 
                *ngFor="let cls of gymData.classes()" 
                class="schedule-item"
                [class.active-session]="cls.currentParticipants >= cls.maxParticipants"
              >
                <div class="time-col">{{ cls.startTime }}</div>
                <div class="desc-col">
                  <strong>{{ cls.title }}</strong>
                  <span>{{ cls.trainerName }} • Phòng {{ cls.roomName }} • {{ cls.dayOfWeek }}</span>
                </div>
                <div class="status-col">
                  <span 
                    class="badge"
                    [ngClass]="cls.currentParticipants >= cls.maxParticipants ? 'badge-danger' : 'badge-success'"
                  >
                    {{ cls.currentParticipants }}/{{ cls.maxParticipants }} Chỗ
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- RIGHT: QUICK CHECK-IN & RECENT FEED -->
        <div class="right-col">
          <!-- QUICK CHECK-IN WIDGET -->
          <div class="panel checkin-desk">
            <div class="panel-header">
              <h3>Trạm Check-in Tức thì</h3>
              <span class="badge badge-success">READY</span>
            </div>

            <div class="qr-scanner-box">
              <div class="scanner-frame">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M3 7V5a2 2 0 0 1 2-2h2M17 3h2a2 2 0 0 1 2 2v2M21 17v2a2 2 0 0 1-2 2h-2M7 21H5a2 2 0 0 1-2-2v-2"/>
                  <rect x="7" y="7" width="10" height="10"/>
                </svg>
              </div>
              <p>
                Đầu quét mã QR Cổng A đang bật<br/>
                <small>Đưa thẻ Apex ID hoặc mã QR ứng dụng vào camera</small>
              </p>
            </div>

            <div class="input-action-row">
              <input 
                type="text" 
                [(ngModel)]="quickScanInput" 
                (keyup.enter)="handleQuickCheckIn()"
                placeholder="Nhập mã thẻ #APX hoặc SĐT..." 
              />
              <button class="btn btn-primary" (click)="handleQuickCheckIn()">Xác nhận vào sàn</button>
            </div>

            <div class="quick-test-pills">
              <small>Thử nhanh:</small>
              <button (click)="testCheckIn('APX-8821')">#APX-8821 (VIP)</button>
              <button (click)="testCheckIn('APX-5412')">#APX-5412 (Hết hạn)</button>
              <button (click)="testCheckIn('APX-9902')">#APX-9902 (Bảo lưu)</button>
            </div>
          </div>

          <!-- RECENT CHECK-INS FEED -->
          <div class="panel">
            <div class="panel-header">
              <h3>Vừa Check-in gần nhất</h3>
              <button routerLink="/admin/qr-checkin" class="btn btn-outline btn-sm">Xem tất cả</button>
            </div>

            <div class="feed-list">
              <div *ngFor="let att of gymData.attendances().slice(0, 5)" class="feed-item">
                <div class="avatar-tag">{{ att.memberAvatar }}</div>
                <div class="feed-info">
                  <strong>{{ att.memberName }} <span class="tag-pkg">{{ att.packageName }}</span></strong>
                  <small>{{ att.checkInTime }} • {{ att.gate }} ({{ att.method }})</small>
                </div>
                <span 
                  class="badge"
                  [ngClass]="{
                    'badge-success': att.status === 'VALID',
                    'badge-warning': att.status === 'WARNING',
                    'badge-danger': att.status === 'EXPIRED'
                  }"
                >
                  {{ att.status === 'VALID' ? 'Hợp lệ' : (att.status === 'WARNING' ? 'Sắp hết' : 'Hết hạn') }}
                </span>
              </div>
            </div>
          </div>

          <!-- NOTICE / LOGS -->
          <div class="panel notice-card">
            <h4>Thông báo vận hành nhanh</h4>
            <ul>
              <li>🔧 <strong>Bảo trì máy Treadmill #04:</strong> Lên lịch kiểm tra motor lúc 22:30 tối nay.</li>
              <li>📑 <strong>Yêu cầu bảo lưu thẻ:</strong> 01 hội viên gửi đơn xin bảo lưu, đã được phê duyệt.</li>
            </ul>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .dashboard-container {
      display: flex;
      flex-direction: column;
      gap: 24px;
    }

    .welcome-banner {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 16px;
      background: linear-gradient(135deg, #0b1326 0%, #131b2e 100%);
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 16px;
      padding: 24px 28px;
    }
    .badge-row {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-bottom: 8px;
    }
    .sub-badge {
      background: rgba(34, 197, 94, 0.15);
      color: #22c55e;
      font-size: 0.72rem;
      font-weight: 800;
      padding: 3px 8px;
      border-radius: 4px;
      letter-spacing: 0.05em;
    }
    .tram-id {
      font-size: 0.72rem;
      color: #94a3b8;
      font-family: var(--font-mono);
    }
    .welcome-title {
      font-size: 1.6rem;
      margin-bottom: 4px;
    }
    .welcome-desc {
      font-size: 0.88rem;
      color: #94a3b8;
    }
    .banner-cta {
      display: flex;
      gap: 10px;
      flex-wrap: wrap;
    }

    /* KPI Grid */
    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));
      gap: 16px;
    }
    .kpi-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 14px;
      padding: 18px 20px;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .kpi-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      font-size: 0.75rem;
      font-weight: 700;
      color: #94a3b8;
      letter-spacing: 0.04em;
    }
    .live-pill {
      background: #22c55e;
      color: #060e20;
      font-size: 0.65rem;
      font-weight: 800;
      padding: 2px 6px;
      border-radius: 4px;
    }
    .kpi-value {
      font-size: 1.8rem;
      font-weight: 800;
      font-family: var(--font-heading);
      color: #f1f5f9;
    }
    .kpi-value small {
      font-size: 0.85rem;
      color: #94a3b8;
      font-weight: normal;
    }
    .progress-bar {
      width: 100%;
      height: 6px;
      background: #131b2e;
      border-radius: 3px;
      overflow: hidden;
      margin: 4px 0;
    }
    .progress-bar .fill {
      height: 100%;
      background: #22c55e;
      border-radius: 3px;
    }
    .kpi-footer {
      font-size: 0.78rem;
      color: #94a3b8;
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-top: auto;
    }
    .trend-up {
      color: #22c55e;
      font-weight: 600;
    }
    .alert-card {
      border-color: rgba(245, 158, 11, 0.3);
    }
    .link-warn {
      color: #f59e0b;
      font-weight: 700;
      text-decoration: none;
    }

    /* Split View */
    .split-view {
      display: grid;
      grid-template-columns: 1.6fr 1fr;
      gap: 20px;
    }
    @media (max-width: 1100px) {
      .split-view {
        grid-template-columns: 1fr;
      }
    }

    .left-col, .right-col {
      display: flex;
      flex-direction: column;
      gap: 20px;
    }

    .legend {
      display: flex;
      gap: 16px;
      font-size: 0.75rem;
      color: #94a3b8;
    }
    .legend-item {
      display: flex;
      align-items: center;
      gap: 6px;
    }
    .dot.normal { width: 8px; height: 8px; background: #3b82f6; border-radius: 50%; }
    .dot.peak { width: 8px; height: 8px; background: #22c55e; border-radius: 50%; }

    .bar-chart {
      display: flex;
      align-items: flex-end;
      justify-content: space-between;
      height: 160px;
      padding: 16px 0 8px;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);
      gap: 8px;
    }
    .bar-group {
      flex: 1;
      display: flex;
      flex-direction: column;
      align-items: center;
      height: 100%;
      justify-content: flex-end;
      gap: 6px;
    }
    .bar-group .bar {
      width: 100%;
      max-width: 28px;
      background: #1c263d;
      border-radius: 4px 4px 0 0;
      transition: height 0.4s;
    }
    .bar-group .bar.highlight {
      background: #22c55e;
      box-shadow: 0 0 12px rgba(34, 197, 94, 0.4);
    }
    .bar-group .bar.peak-bar {
      background: #16a34a;
    }
    .bar-group span {
      font-size: 0.7rem;
      color: #64748b;
    }
    .bar-group.current span {
      color: #22c55e;
      font-weight: 700;
    }

    .alert-box {
      margin-top: 16px;
      padding: 12px 14px;
      background: rgba(245, 158, 11, 0.08);
      border: 1px solid rgba(245, 158, 11, 0.2);
      border-radius: 10px;
      display: flex;
      gap: 12px;
      font-size: 0.8rem;
      color: #fde68a;
    }

    /* Schedule list */
    .schedule-list {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
    .schedule-item {
      display: flex;
      align-items: center;
      gap: 16px;
      padding: 12px 14px;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.06);
      border-radius: 10px;
    }
    .time-col {
      font-size: 0.95rem;
      font-weight: 800;
      font-family: var(--font-mono);
      color: #22c55e;
      width: 55px;
    }
    .desc-col {
      flex: 1;
      display: flex;
      flex-direction: column;
      gap: 2px;
    }
    .desc-col strong {
      font-size: 0.88rem;
      color: #f1f5f9;
    }
    .desc-col span {
      font-size: 0.75rem;
      color: #94a3b8;
    }

    /* Quick Checkin Desk */
    .qr-scanner-box {
      text-align: center;
      padding: 18px;
      background: #131b2e;
      border: 1px dashed rgba(255, 255, 255, 0.15);
      border-radius: 12px;
      margin-bottom: 14px;
    }
    .scanner-frame {
      width: 48px;
      height: 48px;
      margin: 0 auto 8px;
      color: #22c55e;
    }
    .scanner-frame svg {
      width: 100%;
      height: 100%;
    }
    .qr-scanner-box p {
      font-size: 0.82rem;
      color: #f1f5f9;
    }
    .qr-scanner-box small {
      color: #94a3b8;
      font-size: 0.72rem;
    }

    .input-action-row {
      display: flex;
      gap: 8px;
    }
    .input-action-row input {
      flex: 1;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 8px;
      padding: 9px 12px;
      color: #fff;
      font-size: 0.85rem;
      outline: none;
    }
    .input-action-row input:focus {
      border-color: #22c55e;
    }

    .quick-test-pills {
      display: flex;
      align-items: center;
      gap: 6px;
      margin-top: 10px;
      flex-wrap: wrap;
    }
    .quick-test-pills small {
      color: #64748b;
      font-size: 0.72rem;
    }
    .quick-test-pills button {
      background: #1c263d;
      border: 1px solid rgba(255, 255, 255, 0.08);
      color: #94a3b8;
      border-radius: 4px;
      padding: 3px 8px;
      font-size: 0.72rem;
      cursor: pointer;
    }
    .quick-test-pills button:hover {
      color: #22c55e;
      border-color: #22c55e;
    }

    /* Feed */
    .feed-list {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
    .feed-item {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 10px 12px;
      background: #131b2e;
      border-radius: 8px;
    }
    .avatar-tag {
      width: 32px;
      height: 32px;
      border-radius: 8px;
      background: rgba(34, 197, 94, 0.15);
      color: #22c55e;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.75rem;
      flex-shrink: 0;
    }
    .feed-info {
      flex: 1;
    }
    .feed-info strong {
      display: block;
      font-size: 0.82rem;
    }
    .tag-pkg {
      font-size: 0.68rem;
      color: #22c55e;
      font-weight: normal;
    }
    .feed-info small {
      font-size: 0.7rem;
      color: #94a3b8;
    }

    .notice-card h4 {
      font-size: 0.9rem;
      margin-bottom: 12px;
    }
    .notice-card ul {
      list-style: none;
      display: flex;
      flex-direction: column;
      gap: 10px;
      font-size: 0.82rem;
      color: #94a3b8;
    }
  `]
})
export class AdminDashboardComponent {
  gymData = inject(GymDataService);
  auth = inject(AuthService);
  toast = inject(ToastService);
  router = inject(Router);

  quickScanInput = '';

  handleQuickCheckIn() {
    if (!this.quickScanInput.trim()) {
      this.toast.warning('Chú ý', 'Vui lòng nhập mã thẻ (#APX) hoặc SĐT hội viên!');
      return;
    }
    this.testCheckIn(this.quickScanInput);
    this.quickScanInput = '';
  }

  testCheckIn(query: string) {
    const res = this.gymData.processCheckIn(query);
    if (res.success) {
      this.toast.success('Hợp lệ ✓', res.message);
    } else {
      this.toast.error('Từ chối vào sàn ✕', res.message);
    }
  }
}
