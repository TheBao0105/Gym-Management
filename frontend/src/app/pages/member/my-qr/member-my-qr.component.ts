import { Component, inject, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { GymDataService } from '../../../core/services/gym-data.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';

@Component({
  selector: 'app-member-my-qr',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    <div class="my-qr-page">
      <div class="page-header">
        <div>
          <h2>Thẻ Hội Viên Điện Tử & Mã QR Check-in</h2>
          <p class="subtitle">Xuất trình mã này tại đầu đọc cảm biến Cổng A / B hoặc chạm thẻ NFC để mở cửa xoay</p>
        </div>
      </div>

      <div class="qr-layout">
        <!-- DIGITAL PASS CARD -->
        <div class="digital-card-container">
          <div class="membership-pass-card">
            <!-- Card Brand -->
            <div class="pass-header">
              <div class="pass-brand">
                <span class="logo-symbol">⚡</span>
                <div>
                  <h3>APEX GYM ATHLETICS</h3>
                  <small>OFFICIAL MEMBER PASS</small>
                </div>
              </div>
              <span class="pass-tier">{{ currentMember().packageType }} PASS</span>
            </div>

            <!-- Member QR Code Box -->
            <div class="qr-display-box">
              <div class="qr-white-frame">
                <!-- High tech SVG QR Barcode pattern with live Code -->
                <svg viewBox="0 0 160 160" class="qr-svg">
                  <!-- QR Finder patterns -->
                  <rect x="10" y="10" width="40" height="40" fill="#000" rx="4"/>
                  <rect x="16" y="16" width="28" height="28" fill="#fff" rx="2"/>
                  <rect x="22" y="22" width="16" height="16" fill="#000" rx="2"/>

                  <rect x="110" y="10" width="40" height="40" fill="#000" rx="4"/>
                  <rect x="116" y="16" width="28" height="28" fill="#fff" rx="2"/>
                  <rect x="122" y="22" width="16" height="16" fill="#000" rx="2"/>

                  <rect x="10" y="110" width="40" height="40" fill="#000" rx="4"/>
                  <rect x="16" y="116" width="28" height="28" fill="#fff" rx="2"/>
                  <rect x="22" y="122" width="16" height="16" fill="#000" rx="2"/>

                  <!-- Data modules matrix -->
                  <rect x="60" y="15" width="8" height="8" fill="#000"/>
                  <rect x="75" y="20" width="8" height="8" fill="#000"/>
                  <rect x="90" y="15" width="8" height="8" fill="#000"/>
                  <rect x="65" y="35" width="8" height="8" fill="#000"/>
                  <rect x="80" y="40" width="8" height="8" fill="#000"/>
                  <rect x="60" y="60" width="40" height="40" fill="#22c55e" rx="6"/>
                  <!-- Center logo in QR -->
                  <text x="80" y="85" font-size="20" text-anchor="middle" fill="#000" font-weight="900">⚡</text>

                  <rect x="20" y="65" width="8" height="8" fill="#000"/>
                  <rect x="35" y="80" width="8" height="8" fill="#000"/>
                  <rect x="115" y="65" width="8" height="8" fill="#000"/>
                  <rect x="130" y="80" width="8" height="8" fill="#000"/>
                  <rect x="60" y="115" width="8" height="8" fill="#000"/>
                  <rect x="75" y="125" width="8" height="8" fill="#000"/>
                  <rect x="90" y="115" width="8" height="8" fill="#000"/>
                  <rect x="110" y="115" width="8" height="8" fill="#000"/>
                  <rect x="125" y="130" width="8" height="8" fill="#000"/>
                  <rect x="140" y="115" width="8" height="8" fill="#000"/>
                </svg>

                <div class="qr-code-caption font-mono">
                  {{ currentMember().code }}
                </div>
              </div>
              <span class="refresh-hint">● Mã tự động làm mới sau mỗi 60 giây</span>
            </div>

            <!-- Pass Info -->
            <div class="pass-member-meta">
              <div class="meta-row">
                <div>
                  <span class="label">HỘI VIÊN:</span>
                  <strong class="val">{{ currentMember().fullName }}</strong>
                </div>
                <div>
                  <span class="label">GÓI TẬP:</span>
                  <strong class="val text-primary">{{ currentMember().packageName }}</strong>
                </div>
              </div>

              <div class="meta-row">
                <div>
                  <span class="label">HẠN SỬ DỤNG:</span>
                  <strong class="val font-mono">{{ currentMember().expiryDate }}</strong>
                </div>
                <div>
                  <span class="label">BUỔI PT CÒN LẠI:</span>
                  <strong class="val text-cyan font-mono">{{ currentMember().remainingPtSessions }} Buổi</strong>
                </div>
              </div>
            </div>

            <!-- Fast Check-in Simulation Button -->
            <div class="simulation-box">
              <button class="btn btn-primary btn-sim-checkin" (click)="simulateTapCheckIn()">
                ⚡ Chạm Mã QR Vào Sàn Ngay (Mô phỏng Check-in)
              </button>
            </div>
          </div>
        </div>

        <!-- RIGHT: INSTRUCTIONS & ACCESS LOG -->
        <div class="panel instructions-panel">
          <h3>Hướng Dẫn Sử Dụng Thẻ Điện Tử</h3>
          
          <div class="steps-list">
            <div class="step-item">
              <span class="step-num">1</span>
              <div>
                <strong>Khi đến câu lạc bộ:</strong>
                <p>Mở màn hình này trên điện thoại và đưa mã QR lại gần mắt đọc laser tại Cổng A hoặc Cổng B.</p>
              </div>
            </div>

            <div class="step-item">
              <span class="step-num">2</span>
              <div>
                <strong>Cửa xoay mở tự động:</strong>
                <p>Hệ thống nhận diện gói tập hợp lệ, phát tiếng chuông báo 'Bíp' và mở khóa cửa xoay trong vòng 5 giây.</p>
              </div>
            </div>

            <div class="step-item">
              <span class="step-num">3</span>
              <div>
                <strong>Tiện ích tủ đồ thông minh:</strong>
                <p>Mã QR hoặc thẻ này cũng dùng để mở tủ đồ cá nhân Smart Locker tại khu vực phòng thay đồ.</p>
              </div>
            </div>
          </div>

          <div class="emergency-box">
            <h4>Thông Tin Khẩn Cấp Của Bạn</h4>
            <p>Người liên hệ: <strong>{{ currentMember().emergencyContact }}</strong></p>
            <p>Số điện thoại: <strong class="font-mono text-cyan">{{ currentMember().emergencyPhone }}</strong></p>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .my-qr-page {
      display: flex;
      flex-direction: column;
      gap: 20px;
    }
    .page-header h2 { font-size: 1.5rem; }
    .subtitle { font-size: 0.85rem; color: #94a3b8; }

    .qr-layout {
      display: grid;
      grid-template-columns: 1fr 1.2fr;
      gap: 24px;
    }
    @media (max-width: 900px) {
      .qr-layout { grid-template-columns: 1fr; }
    }

    .membership-pass-card {
      background: linear-gradient(135deg, #0b1528 0%, #060e20 100%);
      border: 1px solid rgba(34, 197, 94, 0.4);
      border-radius: 20px;
      padding: 24px;
      display: flex;
      flex-direction: column;
      gap: 20px;
      box-shadow: 0 20px 40px rgba(0, 0, 0, 0.7);
    }

    .pass-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);
      padding-bottom: 14px;
    }
    .pass-brand {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .logo-symbol { font-size: 1.6rem; }
    .pass-brand h3 {
      font-size: 1rem;
      letter-spacing: 0.04em;
      color: #22c55e;
      margin-bottom: 2px;
    }
    .pass-brand small {
      font-size: 0.65rem;
      color: #94a3b8;
      letter-spacing: 0.1em;
    }
    .pass-tier {
      font-size: 0.72rem;
      font-weight: 800;
      background: #22c55e;
      color: #060e20;
      padding: 4px 10px;
      border-radius: 6px;
    }

    .qr-display-box {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 10px;
    }
    .qr-white-frame {
      background: #ffffff;
      padding: 16px;
      border-radius: 16px;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;
      box-shadow: 0 10px 25px rgba(0, 0, 0, 0.4);
    }
    .qr-svg {
      width: 180px;
      height: 180px;
    }
    .qr-code-caption {
      font-size: 1rem;
      font-weight: 800;
      color: #000;
      letter-spacing: 0.08em;
    }
    .refresh-hint {
      font-size: 0.72rem;
      color: #22c55e;
      font-weight: 600;
    }

    .pass-member-meta {
      display: flex;
      flex-direction: column;
      gap: 12px;
      background: #131b2e;
      padding: 14px;
      border-radius: 12px;
    }
    .meta-row {
      display: flex;
      justify-content: space-between;
      font-size: 0.82rem;
    }
    .meta-row .label {
      display: block;
      font-size: 0.65rem;
      color: #64748b;
      font-weight: 700;
      margin-bottom: 2px;
    }

    .simulation-box {
      margin-top: 4px;
    }
    .btn-sim-checkin {
      width: 100%;
      padding: 14px;
      font-size: 0.95rem;
    }

    /* Instructions */
    .steps-list {
      display: flex;
      flex-direction: column;
      gap: 14px;
      margin: 16px 0;
    }
    .step-item {
      display: flex;
      gap: 14px;
      background: #131b2e;
      padding: 14px;
      border-radius: 12px;
    }
    .step-num {
      width: 30px;
      height: 30px;
      border-radius: 50%;
      background: #22c55e;
      color: #060e20;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }
    .step-item strong { display: block; font-size: 0.88rem; margin-bottom: 2px; }
    .step-item p { font-size: 0.8rem; color: #94a3b8; line-height: 1.4; }

    .emergency-box {
      background: rgba(6, 182, 212, 0.08);
      border: 1px solid rgba(6, 182, 212, 0.2);
      border-radius: 10px;
      padding: 14px;
      margin-top: 20px;
    }
    .emergency-box h4 {
      font-size: 0.85rem;
      color: #06b6d4;
      margin-bottom: 8px;
    }
    .emergency-box p {
      font-size: 0.82rem;
      margin-bottom: 4px;
    }
  `]
})
export class MemberMyQrComponent {
  gymData = inject(GymDataService);
  auth = inject(AuthService);
  toast = inject(ToastService);

  currentMember = computed(() => {
    const usr = this.auth.currentUser();
    if (usr?.memberId) {
      return this.gymData.members().find(m => m.id === usr.memberId) || this.gymData.members()[0];
    }
    return this.gymData.members()[0];
  });

  simulateTapCheckIn() {
    const mem = this.currentMember();
    if (!mem) return;

    const res = this.gymData.processCheckIn(mem.code, 'Cổng Chính (Gate A)');
    if (res.success) {
      this.toast.success('Check-in thành công', `Chào mừng ${mem.fullName}! Cửa xoay Cổng A đã mở.`);
    } else {
      this.toast.error('Check-in không thành công', res.message);
    }
  }
}
