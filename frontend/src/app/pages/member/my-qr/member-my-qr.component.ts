import { Component, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { RouterLink } from '@angular/router';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';
import { CheckInDto, MembershipDto, MyQrDto } from '../../../core/models/api.models';
import { forkJoin, finalize } from 'rxjs';

@Component({
  selector: 'app-member-my-qr',
  standalone: true,
  imports: [CommonModule, RouterLink],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">Thẻ QR Check-in của tôi</h1>
          <p class="gp-page-subtitle">Xuất trình mã QR tại quầy lễ tân hoặc máy quét để vào phòng tập</p>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>Đang tải thẻ QR hội viên...</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>Không thể tải mã QR</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadAll()">Thử lại</button>
      </div>

      <!-- QR Card & Check-in History -->
      <div class="gp-qr-grid" *ngIf="!loading() && !error() && qrData() as qr">
        <div class="gp-card gp-qr-card">
          <div class="gp-card-dark-top">
            <div>
              <div class="gp-card-brand">GymPro Member Pass</div>
              <div class="gp-card-holder">{{ auth.currentUser()?.fullName || 'Hội viên GymPro' }}</div>
              <div class="gp-card-email" *ngIf="auth.currentUser()?.email">{{ auth.currentUser()?.email }}</div>
            </div>
            <span class="gp-code-tag mono">{{ qr.memberCode }}</span>
          </div>

          <div class="gp-qr-body">
            <img
              [src]="resolveQrSrc(qr.qrImageBase64)"
              alt="Mã QR Check-in"
              class="gp-qr-img"
            />
            <div class="gp-qr-payload mono">{{ qr.qrPayload }}</div>

            <!-- Gói đang hiệu lực sử dụng hôm nay (validForUse === true) -->
            <div class="gp-membership-pill" *ngIf="activeMembership() as ms; else nonCurrentMembershipTpl">
              <span class="gp-badge gp-badge-success">Đang hiệu lực · {{ ms.packageName }}</span>
              <span class="tabular-nums">Đến {{ ms.endDate }}</span>
            </div>

            <!-- Nếu đồng thời có gói gia hạn nối tiếp ở tương lai -->
            <div class="gp-upcoming-note" *ngIf="activeMembership() && upcomingMembership() as nextMs">
              Đã gia hạn nối tiếp: <strong>{{ nextMs.packageName }}</strong> (bắt đầu từ {{ nextMs.startDate }})
            </div>

            <ng-template #nonCurrentMembershipTpl>
              <div class="gp-alert gp-alert-info" *ngIf="upcomingMembership() as upMs; else noValidOrUpcomingTpl" style="margin-top:12px;text-align:left;">
                <div>
                  <strong>Gói {{ upMs.packageName }} chưa đến ngày hiệu lực</strong><br />
                  <span>Thời gian áp dụng: {{ upMs.startDate }} → {{ upMs.endDate }}</span>
                </div>
              </div>
              <ng-template #noValidOrUpcomingTpl>
                <div class="gp-alert gp-alert-warning" style="margin-top:12px;text-align:left;">
                  <span>{{ fallbackMembershipMessage() }}</span>
                  <a routerLink="/portal/payment" class="btn btn-primary btn-sm">Đăng ký / Gia hạn</a>
                </div>
              </ng-template>
            </ng-template>

            <div class="gp-qr-actions">
              <button
                type="button"
                class="btn btn-secondary"
                [disabled]="rotating()"
                (click)="rotateQr()"
              >
                {{ rotating() ? 'Đang làm mới...' : 'Đổi mã QR bảo mật' }}
              </button>
              <button type="button" class="btn btn-primary" (click)="downloadQrPng()">
                Tải ảnh PNG
              </button>
            </div>

            <p class="gp-qr-note" *ngIf="qr.rotatedAt">
              Lần làm mới gần nhất: <span class="tabular-nums">{{ formatDateTime(qr.rotatedAt) }}</span>
            </p>
          </div>
        </div>

        <div class="gp-card gp-card-pad">
          <h3 style="font-size:1rem;font-weight:700;color:var(--gp-heading);margin-bottom:14px;">
            Lịch sử Check-in của bạn
          </h3>

          <div class="gp-state-box" *ngIf="history().length === 0" style="padding:32px 16px;">
            <h3>Chưa có lượt check-in nào</h3>
            <p>Quét mã QR bên cạnh khi đến phòng tập để ghi nhận buổi tập.</p>
          </div>

          <div class="gp-table-wrap" *ngIf="history().length > 0">
            <table class="gp-table">
              <thead>
                <tr>
                  <th>Thời gian vào</th>
                  <th>Gói áp dụng</th>
                  <th>Trạng thái</th>
                </tr>
              </thead>
              <tbody>
                <tr *ngFor="let c of history()">
                  <td class="tabular-nums">
                    <div>{{ formatDateTime(c.checkInTime) }}</div>
                    <div class="gp-cell-sub" *ngIf="c.checkOutTime">Ra: {{ formatTime(c.checkOutTime) }}</div>
                  </td>
                  <td>
                    <div>{{ c.packageName || '—' }}</div>
                    <div class="gp-cell-sub" *ngIf="c.denialReason">{{ c.denialReason }}</div>
                  </td>
                  <td>
                    <span class="gp-badge" [ngClass]="c.allowed ? 'gp-badge-success' : 'gp-badge-danger'">
                      {{ c.allowed ? (c.status === 'CHECKED_OUT' ? 'Đã ra về' : 'Hợp lệ') : 'Từ chối' }}
                    </span>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .gp-qr-grid {
      display: grid;
      grid-template-columns: 400px 1fr;
      gap: 20px;
      align-items: start;
    }
    .gp-qr-card { overflow: hidden; }
    .gp-card-dark-top {
      background: #101827;
      color: #ffffff;
      padding: 20px 22px;
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
    }
    .gp-card-brand { font-size: 0.75rem; color: #93c5fd; font-weight: 600; text-transform: uppercase; letter-spacing: 0.05em; }
    .gp-card-holder { font-size: 1.125rem; font-weight: 700; margin-top: 4px; }
    .gp-card-email { font-size: 0.78rem; color: #cbd5e1; margin-top: 2px; }
    .gp-upcoming-note { margin-top: 8px; font-size: 0.78rem; color: var(--gp-muted); }
    .gp-code-tag {
      background: rgba(255, 255, 255, 0.12);
      padding: 4px 10px;
      border-radius: 999px;
      font-size: 0.78rem;
      font-weight: 600;
    }
    .gp-qr-body {
      padding: 24px 22px;
      text-align: center;
      display: flex;
      flex-direction: column;
      align-items: center;
    }
    .gp-qr-img {
      width: 220px;
      height: 220px;
      border: 1px solid var(--gp-border);
      border-radius: 12px;
      padding: 8px;
      background: #ffffff;
    }
    .gp-qr-payload {
      margin-top: 10px;
      font-size: 0.75rem;
      color: var(--gp-muted);
      word-break: break-all;
    }
    .gp-membership-pill {
      margin-top: 14px;
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: 0.8125rem;
      color: var(--gp-muted);
    }
    .gp-qr-actions {
      margin-top: 18px;
      display: flex;
      gap: 10px;
      flex-wrap: wrap;
      justify-content: center;
    }
    .gp-qr-note {
      margin-top: 12px;
      font-size: 0.75rem;
      color: var(--gp-subtle);
    }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    @media (max-width: 960px) {
      .gp-qr-grid { grid-template-columns: 1fr; }
    }
  `]
})
export class MemberMyQrComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);

  loading = signal(true);
  rotating = signal(false);
  error = signal<string | null>(null);
  qrData = signal<MyQrDto | null>(null);
  activeMembership = signal<MembershipDto | null>(null);
  upcomingMembership = signal<MembershipDto | null>(null);
  latestFallbackMembership = signal<MembershipDto | null>(null);
  history = signal<CheckInDto[]>([]);

  ngOnInit(): void {
    this.loadAll();
  }

  loadAll(): void {
    this.loading.set(true);
    this.error.set(null);
    forkJoin({
      qr: this.gymApi.getMyQr(),
      ms: this.gymApi.getMyMemberships({ page: 0, size: 10 }),
      chk: this.gymApi.getCheckInHistory({ page: 0, size: 10 })
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ qr, ms, chk }) => {
          this.qrData.set(qr);
          this.resolveMembershipDisplay(ms.content || []);
          this.history.set(chk.content || []);
        },
        error: (err) => {
          this.error.set(err?.error?.message || 'Chỉ tài khoản hội viên mới có thẻ QR check-in.');
        }
      });
  }

  resolveMembershipDisplay(items: MembershipDto[], today: string = this.todayIsoDate()): void {
    const validToday =
      items.find(
        (m) =>
          m.status === 'ACTIVE' &&
          m.validForUse &&
          (!m.endDate || m.endDate >= today) &&
          (!m.startDate || m.startDate <= today)
      ) || null;

    const futureActive =
      items
        .filter((m) => m.status === 'ACTIVE' && !m.validForUse && !!m.startDate && m.startDate > today)
        .sort((a, b) => (a.startDate || '').localeCompare(b.startDate || ''))[0] || null;

    const fallback =
      items.find((m) => m.status === 'PENDING') ||
      items.find((m) => m.status === 'EXPIRED' || (m.status === 'ACTIVE' && !!m.endDate && m.endDate < today)) ||
      null;

    this.activeMembership.set(validToday);
    this.upcomingMembership.set(futureActive);
    this.latestFallbackMembership.set(fallback);
  }

  fallbackMembershipMessage(): string {
    const fb = this.latestFallbackMembership();
    if (!fb) {
      return 'Chưa có gói tập đang hiệu lực.';
    }
    if (fb.status === 'PENDING') {
      return `Gói ${fb.packageName} đang chờ thanh toán kích hoạt.`;
    }
    return `Gói ${fb.packageName} đã hết hạn (${fb.endDate || ''}).`;
  }

  todayIsoDate(now: Date = new Date()): string {
    const parts = new Intl.DateTimeFormat('en-GB', {
      timeZone: 'Asia/Ho_Chi_Minh',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit'
    }).formatToParts(now);
    const year = parts.find((p) => p.type === 'year')?.value;
    const month = parts.find((p) => p.type === 'month')?.value;
    const day = parts.find((p) => p.type === 'day')?.value;
    return `${year}-${month}-${day}`;
  }

  rotateQr(): void {
    this.rotating.set(true);
    this.gymApi
      .rotateMyQr()
      .pipe(finalize(() => this.rotating.set(false)))
      .subscribe({
        next: (qr) => {
          this.qrData.set(qr);
          this.toast.success('Đã làm mới mã QR', 'Mã QR cũ không còn hiệu lực.');
        },
        error: (err) => this.toast.error('Không thể làm mới QR', err?.error?.message || 'Vui lòng thử lại.')
      });
  }

  resolveQrSrc(raw: string | null | undefined): string {
    if (!raw) return '';
    const trimmed = raw.trim();
    return trimmed.startsWith('data:image/') ? trimmed : `data:image/png;base64,${trimmed}`;
  }

  downloadQrPng(): void {
    const qr = this.qrData();
    if (!qr || !isPlatformBrowser(this.platformId)) return;
    const link = document.createElement('a');
    link.href = this.resolveQrSrc(qr.qrImageBase64);
    link.download = `GymPro-QR-${qr.memberCode}.png`;
    link.click();
  }

  formatDateTime(iso: string): string {
    try {
      return new Date(iso).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' });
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
