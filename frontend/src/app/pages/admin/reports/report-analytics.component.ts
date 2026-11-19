import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';

@Component({
  selector: 'app-report-analytics',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="reports-page">
      <div class="page-header">
        <div>
          <h2>Báo Cáo Tài Chính & Phân Tích Hiệu Suất (Admin)</h2>
          <p class="subtitle">Thống kê doanh số chuỗi phòng tập, tăng trưởng hội viên và hiệu quả hoạt động</p>
        </div>
        <div class="header-actions">
          <button class="btn btn-outline" (click)="exportReport('PDF')">📄 Tải Báo Cáo PDF</button>
          <button class="btn btn-primary" (click)="exportReport('EXCEL')">📊 Xuất Báo Cáo Excel</button>
        </div>
      </div>

      <!-- KPI SUMMARY CARDS -->
      <div class="kpi-row">
        <div class="stat-card">
          <span class="label">TỔNG DOANH THU LŨY KẾ</span>
          <strong class="val text-primary">{{ gymData.totalRevenue() | number }} đ</strong>
          <small class="trend">+22.4% so với cùng kỳ</small>
        </div>
        <div class="stat-card">
          <span class="label">TỔNG HỘI VIÊN ĐĂNG KÝ</span>
          <strong class="val">{{ gymData.members().length }} Người</strong>
          <small class="trend">+15 hội viên mới tuần này</small>
        </div>
        <div class="stat-card">
          <span class="label">TỶ LỆ TÁI KÝ / GIA HẠN GÓI</span>
          <strong class="val text-cyan">84.2%</strong>
          <small class="trend">Mục tiêu quý: ≥ 80%</small>
        </div>
        <div class="stat-card">
          <span class="label">TRUNG BÌNH CHECK-IN / NGÀY</span>
          <strong class="val text-amber">286 Lượt</strong>
          <small class="trend">Giờ cao điểm: 18h - 20h</small>
        </div>
      </div>

      <!-- CHARTS SPLIT -->
      <div class="charts-grid">
        <!-- MONTHLY REVENUE BAR CHART -->
        <div class="panel">
          <div class="panel-header">
            <h3>Doanh Thu Theo Tháng (Năm 2026 - Triệu VNĐ)</h3>
            <span class="badge badge-success">+18.5% YoY</span>
          </div>

          <div class="chart-bars-wrap">
            <div class="chart-bar-item">
              <span class="bar-val font-mono">142M</span>
              <div class="bar-fill" style="height: 55%"></div>
              <span class="bar-label">Th.05</span>
            </div>
            <div class="chart-bar-item">
              <span class="bar-val font-mono">168M</span>
              <div class="bar-fill" style="height: 65%"></div>
              <span class="bar-label">Th.06</span>
            </div>
            <div class="chart-bar-item">
              <span class="bar-val font-mono">185M</span>
              <div class="bar-fill" style="height: 72%"></div>
              <span class="bar-label">Th.07</span>
            </div>
            <div class="chart-bar-item">
              <span class="bar-val font-mono">210M</span>
              <div class="bar-fill" style="height: 82%"></div>
              <span class="bar-label">Th.08</span>
            </div>
            <div class="chart-bar-item">
              <span class="bar-val font-mono">230M</span>
              <div class="bar-fill" style="height: 90%"></div>
              <span class="bar-label">Th.09</span>
            </div>
            <div class="chart-bar-item current">
              <span class="bar-val font-mono text-primary">256M*</span>
              <div class="bar-fill highlight" style="height: 98%"></div>
              <span class="bar-label text-primary">Th.10</span>
            </div>
          </div>
        </div>

        <!-- REVENUE SHARE BY PACKAGE -->
        <div class="panel">
          <div class="panel-header">
            <h3>Cơ Cấu Doanh Thu Theo Hạng Gói</h3>
            <span class="badge badge-info">Q3-Q4/2026</span>
          </div>

          <div class="share-breakdown">
            <div class="share-item">
              <div class="share-info">
                <span>VIP Gold Athletics (12 Tháng)</span>
                <strong>42% (148.500.000đ)</strong>
              </div>
              <div class="share-bar"><div class="fill" style="width: 42%; background: #22c55e;"></div></div>
            </div>

            <div class="share-item">
              <div class="share-info">
                <span>Diamond Black All-Access (24 Tháng)</span>
                <strong>28% (98.000.000đ)</strong>
              </div>
              <div class="share-bar"><div class="fill" style="width: 28%; background: #3b82f6;"></div></div>
            </div>

            <div class="share-item">
              <div class="share-info">
                <span>Huấn Luyện Viên PT 1-1 Chuyên Sâu</span>
                <strong>18% (64.200.000đ)</strong>
              </div>
              <div class="share-bar"><div class="fill" style="width: 18%; background: #06b6d4;"></div></div>
            </div>

            <div class="share-item">
              <div class="share-info">
                <span>Standard Fit & VIP Silver</span>
                <strong>12% (42.000.000đ)</strong>
              </div>
              <div class="share-bar"><div class="fill" style="width: 12%; background: #f59e0b;"></div></div>
            </div>
          </div>
        </div>
      </div>

      <!-- TRAINER LEADERBOARD -->
      <div class="panel">
        <div class="panel-header">
          <h3>Bảng Xếp Hạng Hiệu Suất Huấn Luyện Viên (Top Trainers)</h3>
          <span class="badge badge-success">Tháng Này</span>
        </div>

        <div class="data-table-container">
          <table class="data-table">
            <thead>
              <tr>
                <th>HẠNG</th>
                <th>HUẤN LUYỆN VIÊN</th>
                <th>CHUYÊN MÔN</th>
                <th>SỐ HỌC VIÊN KÈM</th>
                <th>ĐÁNH GIÁ SAO</th>
                <th>DOANH SỐ ĐÓNG GÓP</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let t of gymData.trainers(); let i = index">
                <td>
                  <span class="rank-badge" [class.gold]="i === 0" [class.silver]="i === 1" [class.bronze]="i === 2">
                    #{{ i + 1 }}
                  </span>
                </td>
                <td>
                  <div class="trainer-cell">
                    <div class="tr-avatar">{{ t.avatar }}</div>
                    <div>
                      <strong>{{ t.fullName }} ({{ t.nickname }})</strong>
                      <small>{{ t.phone }}</small>
                    </div>
                  </div>
                </td>
                <td>
                  <span class="spec-tag">{{ t.specialty[0] }}</span>
                </td>
                <td><strong>{{ t.totalClients }} Học viên</strong></td>
                <td>
                  <span class="star-rating">★ {{ t.rating }} ({{ t.reviewCount }} reviews)</span>
                </td>
                <td>
                  <strong class="font-mono text-primary">{{ (t.hourlyRate * t.totalClients * 8) | number }} đ</strong>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .reports-page {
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
    .header-actions {
      display: flex;
      gap: 10px;
    }

    .kpi-row {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 16px;
    }
    .stat-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 14px;
      padding: 18px 20px;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .stat-card .label {
      font-size: 0.72rem;
      font-weight: 700;
      color: #94a3b8;
      letter-spacing: 0.04em;
    }
    .stat-card .val {
      font-size: 1.6rem;
      font-weight: 800;
      font-family: var(--font-heading);
    }
    .stat-card .trend {
      font-size: 0.75rem;
      color: #22c55e;
      font-weight: 600;
      margin-top: 4px;
    }

    .charts-grid {
      display: grid;
      grid-template-columns: 1.2fr 1fr;
      gap: 20px;
    }
    @media (max-width: 1024px) {
      .charts-grid {
        grid-template-columns: 1fr;
      }
    }

    .chart-bars-wrap {
      display: flex;
      align-items: flex-end;
      justify-content: space-between;
      height: 200px;
      padding: 20px 10px 10px;
      gap: 12px;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);
    }
    .chart-bar-item {
      flex: 1;
      display: flex;
      flex-direction: column;
      align-items: center;
      height: 100%;
      justify-content: flex-end;
      gap: 8px;
    }
    .bar-val {
      font-size: 0.72rem;
      color: #94a3b8;
    }
    .bar-fill {
      width: 100%;
      max-width: 44px;
      background: #1c263d;
      border-radius: 6px 6px 0 0;
      transition: height 0.4s;
    }
    .bar-fill.highlight {
      background: #22c55e;
      box-shadow: 0 0 16px rgba(34, 197, 94, 0.4);
    }
    .bar-label {
      font-size: 0.75rem;
      color: #64748b;
    }

    /* Share breakdown */
    .share-breakdown {
      display: flex;
      flex-direction: column;
      gap: 16px;
      padding: 10px 0;
    }
    .share-item {
      display: flex;
      flex-direction: column;
      gap: 6px;
    }
    .share-info {
      display: flex;
      justify-content: space-between;
      font-size: 0.82rem;
    }
    .share-info span { color: #cbd5e1; }
    .share-bar {
      height: 6px;
      background: #131b2e;
      border-radius: 3px;
      overflow: hidden;
    }
    .share-bar .fill {
      height: 100%;
      border-radius: 3px;
    }

    /* Leaderboard */
    .rank-badge {
      font-size: 0.75rem;
      font-weight: 800;
      padding: 3px 8px;
      border-radius: 6px;
      background: #131b2e;
      color: #94a3b8;
    }
    .rank-badge.gold { background: #f59e0b; color: #000; }
    .rank-badge.silver { background: #94a3b8; color: #000; }
    .rank-badge.bronze { background: #d97706; color: #fff; }

    .trainer-cell {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .tr-avatar {
      width: 32px;
      height: 32px;
      border-radius: 8px;
      background: #22c55e;
      color: #000;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.75rem;
    }
    .trainer-cell strong {
      display: block;
      font-size: 0.85rem;
    }
    .trainer-cell small {
      font-size: 0.7rem;
      color: #64748b;
    }
    .spec-tag {
      font-size: 0.75rem;
      color: #06b6d4;
    }
    .star-rating {
      color: #f59e0b;
      font-size: 0.82rem;
    }
  `]
})
export class ReportAnalyticsComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  exportReport(type: string) {
    this.toast.success('Báo cáo hoàn tất', `Hệ thống đã xuất file báo cáo tổng hợp dạng ${type} thành công!`);
  }
}
