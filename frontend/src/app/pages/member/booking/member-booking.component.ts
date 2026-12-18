import { Component, DestroyRef, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { GymApiService, toLocalIsoDateTime } from '../../../core/services/gym-api.service';
import { ToastService } from '../../../core/services/toast.service';
import { ScheduleDto, ScheduleIntensity } from '../../../core/models/api.models';
import { EMPTY, Subscription, expand, finalize, reduce } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { I18nService } from '../../../core/services/i18n.service';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';

const BOOKING_DAYS = 7;

interface DayPill {
  isoDate: string;
  dayName: string;
  dateLabel: string;
}

@Component({
  selector: 'app-member-booking',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, TranslatePipe],
  templateUrl: './member-booking.component.html',
  styleUrl: './member-booking.component.scss'
})
export class MemberBookingComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;
  private readonly today = signal(new Date());
  private readonly toast = inject(ToastService);

  schedules = signal<ScheduleDto[]>([]);
  loading = signal(true);
  error = signal(false);
  submitting = signal(false);

  selectedDate = signal('');
  keyword = '';
  confirmTarget = signal<ScheduleDto | null>(null);
  bookingNotes = '';

  readonly next7Days = computed(() => this.buildNext7Days(this.today()));

  readonly filteredSchedules = computed(() => {
    const day = this.selectedDate();
    const dates = new Set(day ? [day] : this.next7Days().map(d => d.isoDate));
    return this.schedules().filter(s => dates.has(s.startTime.slice(0, 10)));
  });

  ngOnInit(): void {
    this.loadSchedules();
  }

  loadSchedules(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    const now = new Date();
    this.today.set(now);
    const selected = this.selectedDate();
    if (selected && !this.next7Days().some(d => d.isoDate === selected)) {
      this.selectedDate.set('');
    }

    const end = new Date(now);
    end.setDate(end.getDate() + BOOKING_DAYS);
    end.setHours(0, 0, 0, 0);
    const filters = {
      keyword: this.keyword.trim() || undefined,
      status: 'SCHEDULED',
      fromTime: toLocalIsoDateTime(now),
      toTime: toLocalIsoDateTime(end),
      size: 100,
      sortBy: 'startTime',
      sortDir: 'asc'
    } as const;
    const fetchPage = (page: number) => this.gymApi.getSchedules({ ...filters, page });
    this.request = fetchPage(0).pipe(
      expand(res => res.page + 1 < res.totalPages ? fetchPage(res.page + 1) : EMPTY),
      reduce((rows, res) => {
        rows.push(...res.content);
        return rows;
      }, [] as ScheduleDto[]),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false))
    ).subscribe({
      next: rows => this.schedules.set(rows),
      error: () => this.error.set(true)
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
          this.toast.success(this.i18n.t('booking.toastCreated'), this.i18n.t('booking.portal.toastBookedMsg', { title: target.title }));
          this.loadSchedules();
        },
        error: (err) => {
          this.toast.error(this.i18n.t('booking.toastCreateError'), (this.i18n.lang() === 'vi' && err?.error?.message) || this.i18n.t('booking.portal.bookingError'));
        }
      });
  }

  intensityBadge(i: ScheduleIntensity | null): string {
    if (i === 'EXTREME' || i === 'HIGH') return 'gp-badge-warning';
    return 'gp-badge-neutral';
  }

  formatDate(iso: string): string {
    return this.i18n.formatDate(iso, { day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  private buildNext7Days(today: Date): DayPill[] {
    const days: DayPill[] = [];
    for (let i = 0; i < BOOKING_DAYS; i++) {
      const d = new Date(today);
      d.setDate(d.getDate() + i);
      const yyyy = d.getFullYear();
      const mm = String(d.getMonth() + 1).padStart(2, '0');
      const dd = String(d.getDate()).padStart(2, '0');
      days.push({
        isoDate: `${yyyy}-${mm}-${dd}`,
        dayName: i === 0 ? this.i18n.t('common.today') : this.i18n.shortWeekday(d.getDay()),
        dateLabel: this.i18n.lang() === 'vi' ? dd + '/' + mm : mm + '/' + dd
      });
    }
    return days;
  }
}
