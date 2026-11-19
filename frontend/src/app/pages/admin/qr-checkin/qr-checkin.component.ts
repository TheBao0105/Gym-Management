import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { Member, AttendanceRecord } from '../../../core/models/gym.model';

@Component({
  selector: 'app-qr-checkin',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="qr-checkin-page">
      <!-- HEADER -->
      <div class="page-title-row">
        <div>
          <h2>Trạm Quét Mã QR & Điểm Danh Hội Viên</h2>
          <p class="subtitle">Kiểm soát cửa xoay Turnstile tự động Cổng A/B - Hệ thống Apex Live Gate</p>
        </div>
        <div class="gate-status-pill">
          <span class="pulse-indicator"></span>
          <span>CỔNG A • CẢM BIẾN QR SẴN SÀNG</span>
        </div>
      </div>

      <!-- MAIN SCANNER GRID -->
      <div class="scanner-grid">
        <!-- SCANNER VIEWFINDER CONSOLE -->
        <div class="panel console-panel">
          <div class="panel-header">
            <h3>Camera Quét Mã QR</h3>
            <span class="badge badge-success">SCANNER ACTIVE</span>
          </div>

          <div class="camera-viewport">
            <div class="laser-scanner"></div>
            <div class="target-bracket tl"></div>
            <div class="target-bracket tr"></div>
            <div class="target-bracket bl"></div>
            <div class="target-bracket br"></div>

            <div class="viewport-center-text">
              <span class="icon-camera">📷</span>
              <p>Đưa mã QR Hội Viên vào vùng quét</p>
              <small>Tương thích mã QR ứng dụng & thẻ cứng RFID</small>
            </div>
          </div>

          <!-- MANUAL CODE INPUT -->
          <div class="scanner-input-box">
            <label class="form-label">Hoặc nhập mã thẻ #APX / Số điện thoại hội viên:</label>
            <div class="input-group">
              <input 
                type="text" 
                class="form-control" 
                [(ngModel)]="scanQuery" 
                (keyup.enter)="handleManualScan()"
                placeholder="ví dụ: APX-8821 hoặc 0987654321..."
              />
              <button class="btn btn-primary" (click)="handleManualScan()">
                Xác nhận vào sàn
              </button>
            </div>
          </div>

          <!-- FAST TEST SCENARIOS -->
          <div class="demo-test-section">
            <span class="test-label">KỊCH BẢN THỬ NGHIỆM ĐIỂM DANH TỨC THÌ:</span>
            <div class="test-buttons-grid">
              <button class="btn-test test-valid" (click)="simulateScan('APX-MEMBER_APX-8821')">
                <span class="indicator green">✓</span>
                <div>
                  <strong>Mã QR Hợp lệ (VIP Gold)</strong>
                  <small>Nguyễn Minh Tâm (#APX-8821)</small>
                </div>
              </button>

              <button class="btn-test test-warn" (click)="simulateScan('APX-5412')">
                <span class="indicator amber">⚠️</span>
                <div>
                  <strong>Sắp hết hạn (≤ 3 ngày)</strong>
                  <small>Trần Hoàng Nam (#APX-5412)</small>
                </div>
              </button>

              <button class="btn-test test-expired" (click)="simulateScan('APX-3319')">
                <span class="indicator red">✕</span>
                <div>
                  <strong>Gói tập Đã Hết Hạn</strong>
                  <small>Đoàn Gia Huy (#APX-3319)</small>
                </div>
              </button>

              <button class="btn-test test-frozen" (click)="simulateScan('APX-9902')">
                <span class="indicator blue">❄️</span>
                <div>
                  <strong>Thẻ Bị Đóng Băng/Bảo Lưu</strong>
                  <small>Phạm Bích Ngọc (#APX-9902)</small>
                </div>
              </button>
            </div>
          </div>
        </div>

        <!-- LIVE RESULT CONSOLE -->
        <div class="panel result-panel">
          <div class="panel-header">
            <h3>Kết Quả Nhận Diện Tức Thì</h3>
            <span class="badge" [ngClass]="lastResult()?.success ? 'badge-success' : 'badge-danger'" *ngIf="lastResult()">
              {{ lastResult()?.success ? 'HỢP LỆ' : 'TỪ CHỐI' }}
            </span>
          </div>

          <!-- No Scan Yet State -->
          <div class="empty-state" *ngIf="!lastResult()">
            <div class="empty-icon">🪪</div>
            <p>Chưa có dữ liệu quét</p>
            <small>Vui lòng bấm nút kịch bản thử nghiệm hoặc quét mã QR ở ô bên trái</small>
          </div>

          <!-- Scan Success Result Card -->
          <div class="result-card" *ngIf="lastResult()">
            <div 
              class="access-status-banner"
              [ngClass]="lastResult()?.success ? 'banner-granted' : 'banner-denied'"
            >
              <div class="banner-icon">{{ lastResult()?.success ? '✓' : '✕' }}</div>
              <div>
                <h4>{{ lastResult()?.success ? 'CHO PHÉP VÀO SÀN • ACCESS GRANTED' : 'TỪ CHỐI VÀO SÀN • ACCESS DENIED' }}</h4>
                <p>{{ lastResult()?.message }}</p>
              </div>
            </div>

            <!-- Member Info Card -->
            <div class="member-detail-box" *ngIf="lastResult()?.member as mem">
              <div class="member-profile-header">
                <div class="avatar-large">{{ mem.avatar }}</div>
                <div class="meta-col">
                  <h3>{{ mem.fullName }}</h3>
                  <span class="code-tag font-mono">{{ mem.code }}</span>
                  <span 
                    class="badge"
                    [ngClass]="{
                      'badge-success': mem.status === 'ACTIVE',
                      'badge-warning': mem.status === 'FROZEN',
                      'badge-danger': mem.status === 'EXPIRED'
                    }"
                  >
                    {{ mem.status }}
                  </span>
                </div>
              </div>

              <div class="detail-matrix">
                <div class="detail-cell">
                  <span>GÓI TẬP:</span>
                  <strong>{{ mem.packageName }}</strong>
                </div>
                <div class="detail-cell">
                  <span>HẠN SỬ DỤNG:</span>
                  <strong class="font-mono text-primary">{{ mem.expiryDate }}</strong>
                </div>
                <div class="detail-cell">
                  <span>BUỔI PT CÒN LẠI:</span>
                  <strong class="text-cyan">{{ mem.remainingPtSessions }} Buổi</strong>
                </div>
                <div class="detail-cell">
                  <span>SỐ ĐIỆN THOẠI:</span>
                  <strong class="font-mono">{{ mem.phone }}</strong>
                </div>
              </div>

              <!-- Quick Action inside result -->
              <div class="quick-renew-prompt" *ngIf="mem.status === 'EXPIRED'">
                <span>⚠️ Hội viên đã hết hạn sử dụng</span>
                <button class="btn btn-primary btn-sm" (click)="renewMemberDirectly(mem.id)">
                  Gia Hạn 3 Tháng Ngay (2.400.000đ)
                </button>
              </div>

              <div class="turnstile-indicator" [class.open]="lastResult()?.success">
                <span class="door-icon">{{ lastResult()?.success ? '🔓' : '🔒' }}</span>
                <span>{{ lastResult()?.success ? 'CỬA XOAY ĐÃ MỞ (TỰ ĐÓNG SAU 5 GIÂY)' : 'CỬA XOAY KHÓA CHẶT' }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- TODAY CHECK-INS LOG TABLE -->
      <div class="panel">
        <div class="panel-header">
          <div>
            <h3>Nhật Ký Check-In Vào Sàn Hôm Nay</h3>
            <p class="panel-subtitle">Tổng số: {{ gymData.attendances().length }} lượt check-in ghi nhận</p>
          </div>
          <button class="btn btn-outline btn-sm" (click)="toast.info('Xuất file', 'Đã tải xuống file báo cáo Excel!')">
            Xuất Excel Nhật Ký
          </button>
        </div>

        <div class="data-table-container">
          <table class="data-table">
            <thead>
              <tr>
                <th>HỘI VIÊN</th>
                <th>MÃ THẺ</th>
                <th>GÓI DỊCH VỤ</th>
                <th>THỜI GIAN VÀO</th>
                <th>CỔNG</th>
                <th>PHƯƠNG THỨC</th>
                <th>TRẠNG THÁI</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let att of gymData.attendances()">
                <td>
                  <div class="table-member">
                    <div class="tbl-avatar">{{ att.memberAvatar }}</div>
                    <strong>{{ att.memberName }}</strong>
                  </div>
                </td>
                <td class="font-mono">{{ att.memberCode }}</td>
                <td>{{ att.packageName }}</td>
                <td class="font-mono text-primary">{{ att.checkInTime }}</td>
                <td>{{ att.gate }}</td>
                <td>
                  <span class="method-tag">{{ att.method === 'QR_SCAN' ? '📷 Quét QR' : '💳 Quẹt Thẻ' }}</span>
                </td>
                <td>
                  <span 
                    class="badge"
                    [ngClass]="{
                      'badge-success': att.status === 'VALID',
                      'badge-warning': att.status === 'WARNING',
                      'badge-danger': att.status === 'EXPIRED'
                    }"
                  >
                    {{ att.status }}
                  </span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .qr-checkin-page {
      display: flex;
      flex-direction: column;
      gap: 24px;
    }
    .page-title-row {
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
    .gate-status-pill {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 8px 14px;
      background: #131b2e;
      border: 1px solid rgba(34, 197, 94, 0.3);
      border-radius: 9999px;
      color: #22c55e;
      font-size: 0.75rem;
      font-weight: 800;
      letter-spacing: 0.05em;
    }
    .pulse-indicator {
      width: 8px;
      height: 8px;
      border-radius: 50%;
      background: #22c55e;
      animation: blink 1s infinite;
    }

    .scanner-grid {
      display: grid;
      grid-template-columns: 1.2fr 1fr;
      gap: 20px;
    }
    @media (max-width: 1024px) {
      .scanner-grid {
        grid-template-columns: 1fr;
      }
    }

    /* Camera Viewport */
    .camera-viewport {
      height: 240px;
      background: #040814;
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 12px;
      position: relative;
      overflow: hidden;
      display: flex;
      align-items: center;
      justify-content: center;
      margin-bottom: 20px;
    }
    .laser-scanner {
      position: absolute;
      top: 0;
      left: 0;
      width: 100%;
      height: 3px;
      background: linear-gradient(90deg, transparent, #22c55e, transparent);
      box-shadow: 0 0 15px #22c55e;
      animation: laserSweep 2s ease-in-out infinite;
    }
    @keyframes laserSweep {
      0% { top: 10%; }
      50% { top: 90%; }
      100% { top: 10%; }
    }

    .target-bracket {
      position: absolute;
      width: 28px;
      height: 28px;
      border-color: #22c55e;
      border-style: solid;
    }
    .target-bracket.tl { top: 20px; left: 20px; border-width: 3px 0 0 3px; }
    .target-bracket.tr { top: 20px; right: 20px; border-width: 3px 3px 0 0; }
    .target-bracket.bl { bottom: 20px; left: 20px; border-width: 0 0 3px 3px; }
    .target-bracket.br { bottom: 20px; right: 20px; border-width: 0 3px 3px 0; }

    .viewport-center-text {
      text-align: center;
      z-index: 2;
    }
    .icon-camera {
      font-size: 2rem;
      display: block;
      margin-bottom: 8px;
    }
    .viewport-center-text p {
      font-size: 0.95rem;
      font-weight: 700;
      color: #f1f5f9;
    }
    .viewport-center-text small {
      color: #94a3b8;
      font-size: 0.75rem;
    }

    .scanner-input-box {
      margin-bottom: 20px;
    }
    .input-group {
      display: flex;
      gap: 10px;
    }

    .demo-test-section {
      background: #131b2e;
      padding: 16px;
      border-radius: 12px;
      border: 1px solid rgba(255, 255, 255, 0.06);
    }
    .test-label {
      display: block;
      font-size: 0.7rem;
      font-weight: 800;
      color: #94a3b8;
      margin-bottom: 12px;
      letter-spacing: 0.05em;
    }
    .test-buttons-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
    }
    @media (max-width: 600px) {
      .test-buttons-grid {
        grid-template-columns: 1fr;
      }
    }
    .btn-test {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 10px 12px;
      border-radius: 8px;
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      color: #f1f5f9;
      cursor: pointer;
      text-align: left;
      transition: all 0.2s;
    }
    .btn-test:hover {
      transform: translateY(-2px);
      border-color: rgba(255, 255, 255, 0.2);
    }
    .btn-test strong {
      display: block;
      font-size: 0.8rem;
    }
    .btn-test small {
      display: block;
      font-size: 0.7rem;
      color: #94a3b8;
    }
    .indicator {
      width: 24px;
      height: 24px;
      border-radius: 6px;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.8rem;
      font-weight: 800;
    }
    .indicator.green { background: rgba(34, 197, 94, 0.2); color: #22c55e; }
    .indicator.amber { background: rgba(245, 158, 11, 0.2); color: #f59e0b; }
    .indicator.red { background: rgba(239, 68, 68, 0.2); color: #ef4444; }
    .indicator.blue { background: rgba(59, 130, 246, 0.2); color: #3b82f6; }

    /* Results */
    .empty-state {
      height: 350px;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      color: #64748b;
      text-align: center;
    }
    .empty-icon {
      font-size: 3rem;
      margin-bottom: 12px;
    }

    .result-card {
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    .access-status-banner {
      display: flex;
      align-items: center;
      gap: 14px;
      padding: 16px 18px;
      border-radius: 12px;
    }
    .banner-granted {
      background: linear-gradient(135deg, rgba(34, 197, 94, 0.2) 0%, rgba(34, 197, 94, 0.05) 100%);
      border: 1px solid #22c55e;
      color: #22c55e;
    }
    .banner-denied {
      background: linear-gradient(135deg, rgba(239, 68, 68, 0.2) 0%, rgba(239, 68, 68, 0.05) 100%);
      border: 1px solid #ef4444;
      color: #ef4444;
    }
    .banner-icon {
      width: 36px;
      height: 36px;
      border-radius: 50%;
      background: currentColor;
      color: #060e20;
      display: flex;
      align-items: center;
      justify-content: center;
      font-weight: 800;
      font-size: 1.2rem;
      flex-shrink: 0;
    }
    .access-status-banner h4 {
      font-size: 0.95rem;
      color: inherit;
      margin-bottom: 2px;
    }
    .access-status-banner p {
      font-size: 0.78rem;
      color: #cbd5e1;
    }

    .member-detail-box {
      background: #131b2e;
      border-radius: 12px;
      padding: 18px;
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    .member-profile-header {
      display: flex;
      align-items: center;
      gap: 16px;
    }
    .avatar-large {
      width: 56px;
      height: 56px;
      border-radius: 14px;
      background: #22c55e;
      color: #060e20;
      font-size: 1.4rem;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .meta-col h3 {
      font-size: 1.15rem;
    }
    .code-tag {
      display: inline-block;
      font-size: 0.75rem;
      color: #22c55e;
      margin-right: 8px;
    }

    .detail-matrix {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 12px;
      background: #0b1326;
      padding: 14px;
      border-radius: 10px;
    }
    .detail-cell span {
      display: block;
      font-size: 0.68rem;
      color: #64748b;
      font-weight: 700;
      margin-bottom: 2px;
    }
    .detail-cell strong {
      font-size: 0.85rem;
      color: #f1f5f9;
    }

    .quick-renew-prompt {
      display: flex;
      align-items: center;
      justify-content: space-between;
      background: rgba(245, 158, 11, 0.1);
      border: 1px solid rgba(245, 158, 11, 0.3);
      padding: 10px 14px;
      border-radius: 8px;
      font-size: 0.8rem;
      color: #f59e0b;
    }

    .turnstile-indicator {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 8px;
      padding: 10px;
      border-radius: 8px;
      background: #1c263d;
      font-size: 0.8rem;
      font-weight: 700;
      color: #94a3b8;
    }
    .turnstile-indicator.open {
      background: rgba(34, 197, 94, 0.15);
      color: #22c55e;
    }

    /* Table styles */
    .table-member {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .tbl-avatar {
      width: 28px;
      height: 28px;
      border-radius: 6px;
      background: #22c55e;
      color: #000;
      font-size: 0.7rem;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .method-tag {
      font-size: 0.75rem;
      color: #94a3b8;
    }
  `]
})
export class QrCheckinComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  scanQuery = '';
  lastResult = signal<{
    success: boolean;
    message: string;
    record?: AttendanceRecord;
    member?: Member;
  } | null>(null);

  handleManualScan() {
    if (!this.scanQuery.trim()) {
      this.toast.warning('Cảnh báo', 'Vui lòng nhập mã thẻ (#APX) hoặc số điện thoại!');
      return;
    }
    this.simulateScan(this.scanQuery);
    this.scanQuery = '';
  }

  simulateScan(code: string) {
    const res = this.gymData.processCheckIn(code);
    this.lastResult.set(res);

    if (res.success) {
      this.toast.success('Check-in thành công', res.message);
    } else {
      this.toast.error('Check-in không hợp lệ', res.message);
    }
  }

  renewMemberDirectly(memberId: string) {
    this.gymData.renewMemberPackage(memberId, 'PKG-01', 3);
    this.toast.success('Thành công', 'Đã gia hạn 3 tháng gói Standard Gym Fit!');
    // Re-verify scan
    this.simulateScan(memberId);
  }
}
