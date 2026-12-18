import { Component, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { RouterLink } from '@angular/router';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { ToastService } from '../../../core/services/toast.service';
import { CheckInDto, MembershipDto, MyQrDto } from '../../../core/models/api.models';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import { forkJoin, finalize } from 'rxjs';

@Component({
  selector: 'app-member-my-qr',
  standalone: true,
  imports: [CommonModule, RouterLink, TranslatePipe],
  templateUrl: './member-my-qr.component.html',
  styleUrl: './member-my-qr.component.scss'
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
