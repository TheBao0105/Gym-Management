import { Component, inject, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { GymDataService } from '../../../core/services/gym-data.service';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-member-history',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="history-page">
      <div class="page-header">
        <div>
          <h2>Lịch Sử Tập Luyện & Điểm Danh Vào Sàn</h2>
          <p class="subtitle">Theo dõi quá trình rèn luyện, số calo tiêu hao và chi tiết từng buổi tập cùng HLV</p>
        </div>
      </div>

      <!-- MONTHLY PERFORMANCE HIGHLIGHTS -->
      <div class="summary-cards">
        <div class="sum-card">
          <span class="label">SỐ BUỔI ĐÃ TẬP THÁNG NÀY</span>
          <strong class="val text-primary">{{ myLogs().length + 11 }} Buổi</strong>
          <small class="trend">Đạt 85% mục tiêu tháng</small>
        </div>

        <div class="sum-card">
          <span class="label">TỔNG NĂNG LƯỢNG ĐỐT CHÁY</span>
          <strong class="val text-amber">{{ totalCalories() | number }} kcal</strong>
          <small class="trend">Trung bình 520 kcal/buổi</small>
        </div>

        <div class="sum-card">
          <span class="label">THỜI LƯỢNG TRUNG BÌNH</span>
          <strong class="val text-cyan">65 Phút</strong>
          <small class="trend">Thời gian nghỉ hợp lý</small>
        </div>

        <div class="sum-card">
          <span class="label">CHUỖI CHUYÊN CẦN</span>
          <strong class="val text-purple">14 Ngày Liên Tục</strong>
          <small class="trend">Huy hiệu: Kỷ luật Thép 🏆</small>
        </div>
      </div>

      <!-- TIMELINE ENTRIES -->
      <div class="timeline-container">
        <div *ngFor="let log of myLogs()" class="workout-card">
          <div class="wc-header">
            <div class="date-badge">
              <span class="d-text font-mono">{{ log.date }}</span>
              <span class="t-text font-mono">{{ log.checkInTime }}</span>
            </div>

            <div class="wc-title-box">
              <h3>{{ log.sessionType }}</h3>
              <span *ngIf="log.trainerName" class="coach-tag">Kèm bởi: {{ log.trainerName }}</span>
            </div>

            <div class="wc-cal-box">
              <span class="cal-num text-amber font-mono">{{ log.caloriesBurned }}</span>
              <small>KCAL ĐÃ ĐỐT</small>
            </div>
          </div>

          <!-- Coach Feedback -->
          <div class="coach-note-box" *ngIf="log.coachFeedback">
            <span class="coach-icon">💬</span>
            <p><strong>Nhận xét của Huấn luyện viên:</strong> "{{ log.coachFeedback }}"</p>
          </div>

          <!-- Exercises Breakdown -->
          <div class="exercises-table-wrap">
            <table class="ex-table">
              <thead>
                <tr>
                  <th>BÀI TẬP</th>
                  <th>SỐ HIỆP (SETS)</th>
                  <th>SỐ LẦN (REPS)</th>
                  <th>MỨC TẠ (KG)</th>
                </tr>
              </thead>
              <tbody>
                <tr *ngFor="let ex of log.exercises">
                  <td><strong>{{ ex.name }}</strong></td>
                  <td class="font-mono">{{ ex.sets }} Hiệp</td>
                  <td class="font-mono">{{ ex.reps }}</td>
                  <td class="font-mono text-primary">{{ ex.weightKg ? (ex.weightKg + ' kg') : 'Bodyweight' }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>

        <div *ngIf="myLogs().length === 0" class="no-logs">
          <p>Chưa có dữ liệu buổi tập nào được ghi nhận.</p>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .history-page {
      display: flex;
      flex-direction: column;
      gap: 20px;
    }
    .page-header h2 { font-size: 1.5rem; }
    .subtitle { font-size: 0.85rem; color: #94a3b8; }

    .summary-cards {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 16px;
    }
    .sum-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 14px;
      padding: 18px 20px;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .sum-card .label {
      font-size: 0.7rem;
      font-weight: 700;
      color: #94a3b8;
    }
    .sum-card .val {
      font-size: 1.5rem;
      font-weight: 800;
      font-family: var(--font-heading);
    }
    .sum-card .trend {
      font-size: 0.72rem;
      color: #22c55e;
    }
    .text-purple { color: #a855f7; }

    .timeline-container {
      display: flex;
      flex-direction: column;
      gap: 18px;
    }
    .workout-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 16px;
      padding: 22px;
      display: flex;
      flex-direction: column;
      gap: 14px;
      transition: all 0.2s;
    }
    .workout-card:hover {
      border-color: rgba(34, 197, 94, 0.3);
    }

    .wc-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 14px;
    }
    .date-badge {
      display: flex;
      flex-direction: column;
      background: #131b2e;
      padding: 8px 12px;
      border-radius: 8px;
      text-align: center;
    }
    .d-text { font-size: 0.82rem; color: #22c55e; font-weight: 700; }
    .t-text { font-size: 0.7rem; color: #64748b; }

    .wc-title-box { flex: 1; }
    .wc-title-box h3 { font-size: 1.15rem; margin-bottom: 2px; }
    .coach-tag { font-size: 0.75rem; color: #06b6d4; }

    .wc-cal-box {
      text-align: right;
    }
    .cal-num { font-size: 1.6rem; font-weight: 800; display: block; }
    .wc-cal-box small { font-size: 0.65rem; color: #64748b; font-weight: 700; }

    .coach-note-box {
      background: rgba(6, 182, 212, 0.08);
      border: 1px solid rgba(6, 182, 212, 0.2);
      border-radius: 10px;
      padding: 10px 14px;
      display: flex;
      align-items: center;
      gap: 10px;
      font-size: 0.82rem;
      color: #cbd5e1;
    }

    .exercises-table-wrap {
      background: #131b2e;
      border-radius: 10px;
      overflow: hidden;
    }
    .ex-table {
      width: 100%;
      border-collapse: collapse;
      font-size: 0.8rem;
    }
    .ex-table th {
      background: #0f182c;
      padding: 10px 14px;
      text-align: left;
      font-size: 0.7rem;
      color: #64748b;
      font-weight: 700;
    }
    .ex-table td {
      padding: 10px 14px;
      border-top: 1px solid rgba(255, 255, 255, 0.05);
    }

    .no-logs {
      text-align: center;
      padding: 40px;
      color: #64748b;
    }
  `]
})
export class MemberHistoryComponent {
  gymData = inject(GymDataService);
  auth = inject(AuthService);

  currentMember = computed(() => {
    const usr = this.auth.currentUser();
    if (usr?.memberId) {
      return this.gymData.members().find(m => m.id === usr.memberId) || this.gymData.members()[0];
    }
    return this.gymData.members()[0];
  });

  myLogs = computed(() => {
    const mem = this.currentMember();
    if (!mem) return [];
    return this.gymData.getMemberWorkoutLogs(mem.id);
  });

  totalCalories = computed(() => {
    return this.myLogs().reduce((sum, l) => sum + l.caloriesBurned, 0) + 4960;
  });
}
