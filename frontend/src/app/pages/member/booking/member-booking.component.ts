import { Component, DestroyRef, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { collectPages, GymApiService, hasBookingConfiguration, slotChanged, toLocalIsoDateTime, watchGymChanges } from '../../../core/services/gym-api.service';
import { ToastService } from '../../../core/services/toast.service';
import { MembershipDto, ScheduleDto, ScheduleIntensity } from '../../../core/models/api.models';
import { Subscription, finalize, switchMap, of, map, timer } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { I18nService } from '../../../core/services/i18n.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';

const BOOKING_DAYS = 7;

interface DayPill {
  isoDate: string;
  dayName: string;
  dateLabel: string;
}

@Component({
  selector: 'app-member-booking',
  host: { '(window:focus)': 'refreshOnReturn()' },
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, TranslatePipe, PaginationComponent],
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
  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;
  readonly packageId = this.query.get('packageId');
  trainerId = signal(Number(this.query.get('trainerId')) || undefined);
  readonly trainerName = this.query.get('trainerName');
  readonly tier = signal(this.query.get('tier') ?? undefined);
  readonly selectedMembershipId = signal(Number(this.query.get('membershipId')) || null);
  typeFilter = signal<'all' | 'group' | 'pt'>(this.query.get('type') === 'pt' ? 'pt' : this.query.get('type') === 'group' ? 'group' : 'all');
  availableOnly = this.query.get('available') === 'true';
  advancedOpen = false;
  readonly memberships = signal<MembershipDto[]>([]);
  readonly selectedPasses = computed(() => {
    const id = this.selectedMembershipId();
    return id == null ? this.memberships() : this.memberships().filter(p => p.id === id);
  });
  readonly showPassFilter = computed(() => !this.tier() && (
    this.memberships().length > 1 || (this.selectedMembershipId() !== null && !this.selectedPasses().length)
  ));

  get hasAdvancedFilters(): boolean {
    return this.availableOnly || !!this.keyword.trim()
      || (!this.selectedDate() && !this.allUpcoming());
  }

  private confirmedPassId?: number;
  loading = signal(true);
  error = signal(false);
  submitting = signal(false);
  readonly waitlist = signal<number[]>([]);

  selectedDate = signal('');
  allUpcoming = signal(true);
  readonly todayDate = computed(() => this.next7Days()[0].isoDate);
  keyword = '';
  confirmTarget = signal<ScheduleDto | null>(null);
  readonly bookingTime = timer(0, 1000).pipe(map(() => new Date()));
  bookingNotes = '';

  readonly next7Days = computed(() => this.buildNext7Days(this.today()));

  readonly pageSize = 9;
  readonly requestedPage = signal(0);
  readonly totalPages = computed(() => Math.ceil(this.filteredSchedules().length / this.pageSize));
  readonly page = computed(() => Math.max(0, Math.min(this.requestedPage(), this.totalPages() - 1)));
  readonly visibleSlots = computed(() => {
    const start = this.page() * this.pageSize;
    return this.filteredSchedules().slice(start, start + this.pageSize);
  });
  slotKey(_index: number, slot: ScheduleDto): number { return slot.id; }

  readonly filteredSchedules = computed(() => {
    const day = this.selectedDate();
    const dates = new Set(day ? [day] : this.next7Days().map(d => d.isoDate));
    const type = this.typeFilter();
    const all = this.allUpcoming();
    return this.schedules().filter(s => (all || dates.has(s.startTime.slice(0, 10)))
      && (type === 'all' || !!s.personalTraining === (type === 'pt'))
      && hasBookingConfiguration(s)
      && (this.tier() || this.passFor(s)));
  });

  constructor() {
    watchGymChanges(() => this.refreshOnReturn(true), false);
  }

  ngOnInit(): void {
    this.loadSchedules();
  }

  refreshOnReturn(recheckSelection = false): void | false {
    if (this.confirmTarget() && !recheckSelection) return;
    if (this.loading() || this.submitting() || !this.request?.closed) return false;
    this.loadSchedules(true);
  }

  loadSchedules(quiet = false): void {
    this.request?.unsubscribe();
    if (!quiet) {
      this.requestedPage.set(0);
      this.loading.set(true);
    }
    this.error.set(false);
    const now = new Date();
    this.today.set(now);
    const selected = this.selectedDate();
    if (selected && selected < this.todayDate()) {
      this.selectedDate.set('');
    }

    const specific = this.selectedDate() && !this.next7Days().some(d => d.isoDate === this.selectedDate());
    const start = specific ? new Date(this.selectedDate() + 'T00:00') : now;
    const end = new Date(start);
    end.setDate(end.getDate() + (specific ? 1 : BOOKING_DAYS));
    end.setHours(0, 0, 0, 0);
    const filters = {
      keyword: this.keyword.trim() || undefined,
      status: 'SCHEDULED',
      trainerId: this.trainerId(),
      personalTraining: this.typeFilter() === 'all' ? undefined : this.typeFilter() === 'pt',
      availableOnly: this.availableOnly || undefined,
      fromTime: toLocalIsoDateTime(start),
      toTime: this.allUpcoming() ? undefined : toLocalIsoDateTime(end),
      size: 100,
      sortBy: 'startTime',
      sortDir: 'asc'
    } as const;
    const preview = this.tier();
    const passes$ = preview ? of<MembershipDto[]>([]) : collectPages(page =>
      this.gymApi.getMyMemberships({ status: 'ACTIVE', page, size: 100 })
    ).pipe(map(rows => rows
      .filter(p => p.status === 'ACTIVE' && p.startDate && p.endDate && p.endDate >= this.todayDate())
      .sort((a, b) => a.endDate!.localeCompare(b.endDate!) || a.id - b.id)));

    this.request = passes$.pipe(
      switchMap(passes => {
        if (!preview && !passes.some(p => p.groupClasses || (p.ptSessionsRemaining ?? 0) > 0)) {
          return of({ rows: [] as ScheduleDto[], passes, waiting: [] as number[] });
        }
        // A single contract can use the existing server-side tier and trainer filters.
        const pass = passes.length === 1 ? passes[0] : undefined;
        const tier = preview ?? pass?.accessCategory ?? undefined;
        const packageId = preview ? Number(this.packageId) || undefined : pass?.packageId;
        return collectPages(page => this.gymApi.getSchedules({ ...filters, tier, packageId, page }))
          .pipe(switchMap(rows => {
            const hasFullClass = !preview && rows.some(slot => !slot.personalTraining && slot.availableSpots <= 0);
            const waiting = hasFullClass ? this.gymApi.myWaitlist() : of<number[]>([]);
            return waiting.pipe(map(ids => ({ rows, passes, waiting: ids })));
          }));
      }),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false))
    ).subscribe({
      next: ({ rows, passes, waiting }) => {
        this.waitlist.set(waiting);
        this.schedules.set(rows);
        this.memberships.set(passes);
        const selected = this.confirmTarget();
        if (selected) {
          const latest = rows.find(row => row.id === selected.id);
          if (!latest || slotChanged(selected, latest) || this.restriction(latest)
              || this.passFor(latest)?.id !== this.confirmedPassId) {
            this.closeConfirm();
            this.toast.warning(this.i18n.t('schedule.slotChanged'));
          } else {
            this.confirmTarget.set(latest);
          }
        }
      },
      error: () => {
        this.schedules.set([]);
        this.memberships.set([]);
        this.closeConfirm();
        this.error.set(true);
      }
    });
  }

  showMySchedule(): void {
    this.tier.set(undefined);
    this.trainerId.set(undefined);
    this.typeFilter.set('all');
    this.selectedMembershipId.set(null);
    this.loadSchedules();
  }

  private covers(pass: MembershipDto, day: string, slot?: ScheduleDto): boolean {
    if ((pass.frozenUntil && day <= pass.frozenUntil) || !pass.startDate || !pass.endDate || day < pass.startDate || day > pass.endDate) return false;
    if (!slot) return true;
    if (pass.accessCategory && slot.eligibleCategories && !slot.eligibleCategories.includes(pass.accessCategory)) return false;
    if (!slot.personalTraining) return !!pass.groupClasses && !pass.ptOnly;
    return slot.ptBookingReady !== false && (pass.ptSessionsRemaining ?? 0) > 0
      && (slot.ptPackageIds == null || slot.ptPackageIds.includes(pass.packageId));
  }

  passFor(slot: ScheduleDto): MembershipDto | undefined {
    const day = slot.startTime.slice(0, 10);
    return this.selectedPasses().find(p => this.covers(p, day, slot));
  }

  creditsOn(startTime: string, slot?: ScheduleDto): number {
    const date = startTime.slice(0, 10);
    return this.selectedPasses().reduce((count, pass) =>
      this.covers(pass, date, slot) ? count + (pass.ptSessionsRemaining ?? 0) : count, 0);
  }

  restriction(slot: ScheduleDto): string | null {
    if (slot.availableSpots <= 0) return slot.personalTraining ? 'schedule.ptFull' : 'booking.portal.fullBtn';
    if (this.tier()) return 'access.preview';
    return this.passFor(slot) ? null : 'access.upgrade';
  }

  readonly emptyMessage = computed(() => {
    if (this.tier()) return 'access.noSessions';
    const passes = this.selectedPasses();
    if (!passes.length) return this.selectedMembershipId() ? 'access.passUnavailable' : 'access.noActivePass';
    if (passes.every(p => p.accessCategory === 'SELF')) return 'access.descriptionSELF';
    if (!passes.some(p => (p.ptSessionsRemaining ?? 0) > 0)
      && (this.typeFilter() === 'pt' || !passes.some(p => p.groupClasses))) {
      return passes.some(p => p.ptSessionsIncluded) ? 'schedule.ptExhausted' : 'schedule.ptNoPass';
    }
    return 'access.noCoveredSlots';
  });

  selectDate(isoDate: string, all = false): void {
    const inWeek = (value: string) => !value || this.next7Days().some(d => d.isoDate === value);
    const reload = this.allUpcoming() !== all || !inWeek(this.selectedDate()) || !inWeek(isoDate);
    this.allUpcoming.set(all);
    this.requestedPage.set(0);
    this.selectedDate.set(isoDate);
    if (reload) this.loadSchedules();
  }

  toggleWaitlist(slot: ScheduleDto): void {
    const pass = this.passFor(slot);
    if (this.submitting() || this.tier() || !pass || slot.personalTraining || slot.availableSpots > 0) return;
    const leaving = this.waitlist().includes(slot.id);
    const request = leaving ? this.gymApi.leaveWaitlist(slot.id) : this.gymApi.joinWaitlist(slot.id, pass.id);
    this.submitting.set(true);
    request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.submitting.set(false))).subscribe({
      next: () => {
        this.waitlist.update(ids => leaving ? ids.filter(id => id !== slot.id) : [...ids, slot.id]);
        this.toast.success(this.i18n.t(leaving ? 'booking.leftWaitlist' : 'booking.onWaitlist'));
      },
      error: err => {
        this.toast.error(this.i18n.t('booking.toastCreateError'), err?.error?.message || this.i18n.t('schedule.slotChanged'));
        this.loadSchedules();
      }
    });
  }

  openConfirm(s: ScheduleDto): void {
    if (this.restriction(s)) return;
    this.confirmedPassId = this.passFor(s)?.id;
    this.confirmTarget.set(s);
    this.bookingNotes = '';
  }

  closeConfirm(): void {
    if (!this.submitting()) this.confirmTarget.set(null);
  }

  submitBooking(): void {
    const target = this.confirmTarget();
    if (!target || this.submitting() || this.restriction(target)
        || !this.confirmedPassId || this.passFor(target)?.id !== this.confirmedPassId) return;
    this.submitting.set(true);
    this.gymApi
      .createBooking({
        scheduleId: target.id,
        membershipId: this.confirmedPassId,
        notes: this.bookingNotes.trim() || undefined
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: booking => {
          this.confirmTarget.set(null);
          this.toast.success(this.i18n.t('booking.toastCreated'), this.i18n.t('booking.portal.toastBookedMsg', {
            title: target.title, time: this.i18n.formatDateTime(booking.createdAt)
          }));
          this.loadSchedules();
        },
        error: (err) => {
          this.toast.error(this.i18n.t('booking.toastCreateError'), (this.i18n.lang() === 'vi' && err?.error?.message) || this.i18n.t('booking.portal.bookingError'));
          this.confirmTarget.set(null);
          this.loadSchedules();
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
