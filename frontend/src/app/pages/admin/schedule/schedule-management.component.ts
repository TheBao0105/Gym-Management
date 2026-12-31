import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { collectPages, GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  BookingDto,
  MembershipDto,
  PackageDto,
  RoomDto,
  ScheduleDto,
  ScheduleIntensity,
  ScheduleStatus,
  TrainerDto
} from '../../../core/models/api.models';
import { finalize, Observable, Subscription } from 'rxjs';

@Component({
  selector: 'app-schedule-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './schedule-management.component.html',
  styleUrl: './schedule-management.component.scss'
})
export class ScheduleManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  schedules = signal<ScheduleDto[]>([]);
  rooms = signal<RoomDto[]>([]);
  trainers = signal<TrainerDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  roomFilter: number | null = null;
  trainerFilter: number | null = null;
  statusFilter: ScheduleStatus | '' = '';
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  tier?: string;
  packageId?: number;
  choosing = signal(true);
  packages = signal<PackageDto[]>([]);
  get selected() { return this.packages().find(p => p.id === this.packageId); }
  types = ['all', 'group', 'pt'];
  typeFilter = 'all';
  availableOnly = false;

  modalOpen = signal(false);
  editingSchedule = signal<ScheduleDto | null>(null);
  modalErrorKey = signal<string | null>(null);
  modalError = signal<string | null>(null);

  cancelDialogOpen = signal(false);
  cancellingSchedule = signal<ScheduleDto | null>(null);

  readonly weekdays = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
  readonly today = this.toInputLocal(new Date()).slice(0, 10);
  scope = 'ONE';
  readonly views = ['list', 'day', 'week', 'month'] as const;
  view = signal<typeof this.views[number]>('list');
  cursor = signal(this.today);
  private fetching?: Subscription;
  private rosterRequest?: Subscription;
  roster = signal<PackageDto | ScheduleDto | null>(null);
  rosterLoading = signal(false);
  rosterFailed = signal(false);
  allPackages = signal(false);
  rosterPage = signal(0);
  private registrations = signal<(MembershipDto | BookingDto)[]>([]);
  readonly members = computed(() => {
    const rows = this.registrations();
    const target = this.roster();
    if (!target || !('startTime' in target) || this.allPackages() || !this.packageId) return rows;
    return rows.filter(row => row.packageId === this.packageId);
  });
  readonly rosterPages = computed(() => Math.ceil(this.members().length / this.size));
  readonly visibleMembers = computed(() => this.members().slice(
    this.rosterPage() * this.size, (this.rosterPage() + 1) * this.size
  ));

  openRoster(target: PackageDto | ScheduleDto): void {
    this.rosterRequest?.unsubscribe();
    this.roster.set(target);
    this.allPackages.set(false);
    this.rosterPage.set(0);
    this.registrations.set([]);
    this.rosterFailed.set(false);
    this.rosterLoading.set(true);
    this.loadRoster(target);
  }

  private loadRoster(target: PackageDto | ScheduleDto): void {
    const request: Observable<(BookingDto | MembershipDto)[]> = 'startTime' in target
      ? collectPages(page => this.gymApi.getBookings({ scheduleId: target.id, page, size: 100 }))
      : collectPages(page => this.gymApi.getMemberships({ packageId: target.id, status: 'ACTIVE', page, size: 100 }));
    this.rosterRequest = request.pipe(finalize(() => this.rosterLoading.set(false))).subscribe({
      next: rows => {
        this.rosterFailed.set(false);
        const members = new Map<number, BookingDto | MembershipDto>();
        for (const row of rows) {
          if (row.status === 'CANCELLED') continue;
          if (!('startTime' in target) && (row.packageId !== target.id || row.status !== 'ACTIVE')) continue;
          if (!members.has(row.memberId)) members.set(row.memberId, row);
        }
        this.registrations.set([...members.values()].sort((a, b) => a.memberName.localeCompare(b.memberName, 'vi')));
        if (this.rosterPage() >= this.rosterPages()) this.rosterPage.set(Math.max(0, this.rosterPages() - 1));
      },
      error: () => this.rosterFailed.set(true)
    });
  }

  closeRoster(): void {
    this.rosterRequest?.unsubscribe();
    this.roster.set(null);
    this.registrations.set([]);
  }

  ngOnDestroy(): void {
    this.rosterRequest?.unsubscribe();
    this.fetching?.unsubscribe();
  }
  readonly dates = computed(() => {
    const date = new Date(this.cursor() + 'T00:00:00');
    const view = this.view();
    if (view === 'list') return [];
    if (view === 'week') date.setDate(date.getDate() - (date.getDay() + 6) % 7);
    if (view === 'month') date.setDate(1);
    const days = view === 'day' ? 1 : view === 'week' ? 7 :
      new Date(date.getFullYear(), date.getMonth() + 1, 0).getDate();
    return Array.from({length: days}, () => {
      const day = this.toInputLocal(date).slice(0, 10);
      date.setDate(date.getDate() + 1);
      return day;
    });
  });
  readonly calendar = computed(() => {
    const grouped = new Map<string, ScheduleDto[]>();
    for (const slot of this.schedules()) {
      const date = slot.startTime.slice(0,10);
      if (!grouped.has(date)) grouped.set(date, []);
      grouped.get(date)!.push(slot);
    }
    return this.dates().map(day => ({
      day, column: (new Date(day + 'T00:00:00').getDay() + 6) % 7 + 1, items: grouped.get(day) || []
    }));
  });

  move(step: number): void {
    const date = new Date(this.cursor() + 'T00:00:00');
    if (this.view() === 'month') date.setMonth(date.getMonth() + step, 1);
    else date.setDate(date.getDate() + step * (this.view() === 'week' ? 7 : 1));
    this.cursor.set(this.toInputLocal(date).slice(0, 10));
    this.search();
  }

  editable(slot: ScheduleDto): boolean {
    return slot.status === 'SCHEDULED' && new Date(slot.startTime).getTime() > Date.now();
  }

  repeat = false;
  daysOfWeek: string[] = [];
  repeatUntil = '';
  legacyEndDate = '';

  form: {
    title: string;
    category: string;
    intensity: ScheduleIntensity;
    roomId: number | null;
    trainerId: number | null;
    personalTraining: boolean;
    date: string;
    startTime: string;
    endTime: string;
    capacity: number;
    description: string;
  } = {
    title: '',
    category: '',
    intensity: 'MEDIUM',
    roomId: null,
    trainerId: null,
    personalTraining: false,
    date: '',
    startTime: '',
    endTime: '',
    capacity: 20,
    description: ''
  };

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(params => {
      this.closeRoster();
      if (params.has('schedule')) {
        const id = Number(params.get('schedule'));
        if (id && !this.packages().length) {
          this.loadPackages(false, id);
        } else {
          const pkg = this.packages().find(p => p.id === id);
          if (id && !pkg) this.loadPackages();
          else this.showSchedules(pkg);
        }
      } else if (params.has('tier') || params.has('type') || params.has('available')) {
        this.choosing.set(false);
        this.tier = params.get('tier') ?? undefined;
        this.packageId = Number(params.get('packageId')) || undefined;
        this.typeFilter = params.get('type') ?? 'all';
        this.availableOnly = params.get('available') === 'true';
        this.search();
      } else {
        this.loadPackages();
      }
    });
    watchGymChanges(() => {
      const roster = this.roster();
      if (roster) {
        if ('startTime' in roster && this.rosterRequest?.closed) this.loadRoster(roster);
        return;
      }
      if (this.loading() || this.modalOpen() || this.cancelDialogOpen() || this.submitting() ||
          (this.fetching && !this.fetching.closed)) return false;
      if (this.choosing()) this.loadPackages(true);
      else this.loadSchedules(true);
      return;
    });
  }

  ngOnInit(): void {
    this.loadLookups();
  }

  navigateSchedule(schedule?: number | 'all'): void {
    void this.router.navigate([], {
      relativeTo: this.route, queryParams: { schedule }, replaceUrl: !this.choosing()
    });
  }

  loadPackages(quiet = false, openId?: number): void {
    this.fetching?.unsubscribe();
    this.choosing.set(true);
    if (!quiet) this.loading.set(true);
    this.fetching = collectPages(page => this.gymApi.getPackages({ status: 'ACTIVE', page, size: 100 }))
      .pipe(finalize(() => this.loading.set(false))).subscribe({
        next: rows => {
          this.error.set(null);
          this.packages.set(rows.sort((a, b) =>
            (a.category ?? '').localeCompare(b.category ?? '') || a.durationDays - b.durationDays ||
            a.ptSessionsIncluded - b.ptSessionsIncluded));
          const pkg = rows.find(p => p.id === openId);
          if (pkg) this.showSchedules(pkg);
        },
        error: () => this.error.set(this.i18n.t('schedule.errorFallback'))
      });
  }

  showSchedules(pkg?: PackageDto): void {
    this.choosing.set(false);
    this.tier = pkg?.category ?? undefined;
    this.packageId = pkg?.id;
    this.types = !pkg || (pkg.groupClasses && pkg.ptSessionsIncluded > 0)
      ? ['all', 'group', 'pt'] : [pkg.groupClasses ? 'group' : 'pt'];
    this.typeFilter = this.types[0];
    this.availableOnly = false;
    this.statusFilter = '';
    this.keyword = '';
    this.roomFilter = this.trainerFilter = null;
    this.view.set('list');
    this.cursor.set(this.today);
    this.search();
  }

  private loadLookups(): void {
    collectPages(page => this.gymApi.getRooms({ page, size: 100 })).subscribe({
      next: rows => this.rooms.set(rows),
      error: () => this.toast.error(this.i18n.t('schedule.errorFallback'))
    });
    collectPages(page => this.gymApi.getTrainers({ page, size: 100 })).subscribe({
      next: rows => this.trainers.set(rows),
      error: () => this.toast.error(this.i18n.t('schedule.errorFallback'))
    });
  }

  loadSchedules(quiet = false): void {
    if (this.choosing()) return;
    if (quiet && this.fetching && !this.fetching.closed) return;
    this.fetching?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    const dates = this.dates();
    const filters = {
      keyword: this.keyword.trim() || undefined,
      roomId: this.roomFilter ?? undefined,
      trainerId: this.trainerFilter ?? undefined,
      status: this.availableOnly ? undefined : this.statusFilter || undefined,
      personalTraining: this.typeFilter === 'all' ? undefined : this.typeFilter === 'pt',
      availableOnly: this.availableOnly || undefined,
      tier: this.tier,
      packageId: this.packageId,
      sortBy: 'startTime'
    };
    if (dates.length) {
      const until = new Date(dates[dates.length - 1] + 'T00:00:00');
      until.setDate(until.getDate() + 1);
      this.fetching = collectPages(page => this.gymApi.getSchedules({
        ...filters, page, size: 100, sortDir: 'asc',
        fromTime: dates[0] + 'T00:00:00', toTime: this.toInputLocal(until)
      })).pipe(finalize(() => this.loading.set(false))).subscribe({
        next: slots => this.schedules.set(slots),
        error: err => this.error.set(err?.error?.message || this.i18n.t('schedule.errorFallback'))
      });
      return;
    }
    this.fetching = this.gymApi
      .getSchedules({
        ...filters,
        page: this.page(),
        size: this.size,
        sortDir: this.availableOnly ? 'asc' : 'desc'
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.schedules.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('schedule.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadSchedules();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadSchedules();
  }

  openCreateModal(): void {
    this.loadLookups();
    this.editingSchedule.set(null);
    this.modalErrorKey.set(null);
    this.modalError.set(null);
    const tomorrow = new Date(Date.now() + 24 * 60 * 60 * 1000);
    tomorrow.setHours(Math.max(6, Math.min(tomorrow.getHours(), 21)), 0, 0, 0);
    this.repeat = false;
    this.legacyEndDate = '';
    const start = this.toInputLocal(tomorrow);
    const end = this.toInputLocal(new Date(tomorrow.getTime() + 60 * 60 * 1000));
    this.form = {
      title: '',
      category: 'Group-X',
      intensity: 'MEDIUM',
      roomId: this.rooms()[0]?.id ?? null,
      trainerId: null,
      personalTraining: false,
      date: start.slice(0, 10),
      startTime: start.slice(11),
      endTime: end.slice(11),
      capacity: 20,
      description: ''
    };
    this.modalOpen.set(true);
  }

  openEditModal(s: ScheduleDto): void {
    this.loadLookups();
    this.repeat = false;
    this.legacyEndDate = s.startTime.slice(0, 10) === s.endTime.slice(0, 10) ? '' : s.endTime.slice(0, 10);
    this.scope = 'ONE';
    this.editingSchedule.set(s);
    this.modalErrorKey.set(null);
    this.modalError.set(null);
    this.form = {
      title: s.title,
      category: s.category || '',
      intensity: s.intensity || 'MEDIUM',
      roomId: s.roomId,
      trainerId: s.trainerId,
      personalTraining: !!s.personalTraining,
      date: s.startTime.slice(0, 10),
      startTime: s.startTime.slice(11, 16),
      endTime: s.endTime.slice(11, 16),
      capacity: s.capacity,
      description: s.description || ''
    };
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) this.modalOpen.set(false);
  }

  displayModalError(): string | null {
    const key = this.modalErrorKey();
    return key ? this.i18n.t(key) : this.modalError();
  }

  chooseType(pt: boolean): void {
    if (this.form.personalTraining === pt || this.editingSchedule()?.bookedCount) return;
    this.form.personalTraining = pt;
    this.form.capacity = pt ? 1 : this.editingSchedule()?.capacity ?? 20;
    if (['Group-X', 'PT 1-1', ''].includes(this.form.category)) this.form.category = pt ? 'PT 1-1' : 'Group-X';
  }

  toggleRepeat(enabled: boolean): void {
    this.repeat = enabled;
    if (!enabled || !this.form.date) return;
    const date = new Date(this.form.date + 'T12:00');
    this.daysOfWeek = [this.weekdays[(date.getDay() + 6) % 7]];
    date.setDate(date.getDate() + 27);
    this.repeatUntil = this.toInputLocal(date).slice(0, 10);
  }

  toggleDay(day: string): void {
    this.daysOfWeek = this.daysOfWeek.includes(day)
      ? this.daysOfWeek.filter(d => d !== day) : [...this.daysOfWeek, day];
  }

  get maxRepeatDate(): string {
    if (!this.form.date) return '';
    const date = new Date(this.form.date + 'T12:00');
    date.setDate(date.getDate() + 365);
    return this.toInputLocal(date).slice(0, 10);
  }

  get occurrenceDates(): string[] {
    if (!this.form.date || !this.repeatUntil || this.repeatUntil > this.maxRepeatDate) return [];
    const dates: string[] = [];
    const last = new Date(this.repeatUntil + 'T12:00');
    for (const d = new Date(this.form.date + 'T12:00'); d <= last; d.setDate(d.getDate() + 1)) {
      if (this.daysOfWeek.includes(this.weekdays[(d.getDay() + 6) % 7])) {
        dates.push(this.toInputLocal(d).slice(0, 10));
      }
    }
    return dates;
  }

  saveSchedule(): void {
    if (this.submitting()) return;
    this.modalErrorKey.set(null);
    this.modalError.set(null);
    if (!this.form.title.trim() || !this.form.roomId || !this.form.date || !this.form.startTime || !this.form.endTime) {
      this.modalErrorKey.set('validation.scheduleFieldsRequired');
      return;
    }

    const startTime = `${this.form.date}T${this.form.startTime}:00`;
    const endTime = `${this.legacyEndDate || this.form.date}T${this.form.endTime}:00`;
    if (new Date(endTime).getTime() - new Date(startTime).getTime() > 4 * 3600000) {
      this.modalErrorKey.set('access.tooLong');
      return;
    }
    if (endTime <= startTime) {
      this.modalErrorKey.set('schedule.timeError');
      return;
    }
    if (this.form.startTime < '06:00' || this.form.endTime > '22:00' || this.legacyEndDate) {
      this.modalErrorKey.set('schedule.openHours');
      return;
    }
    if (this.form.personalTraining && !this.form.trainerId) {
      this.modalErrorKey.set('schedule.ptTrainer');
      return;
    }
    if (this.repeat && !this.occurrenceDates.length) {
      this.modalErrorKey.set('schedule.repeatError');
      return;
    }

    this.submitting.set(true);
    const editing = this.editingSchedule();
    const payload = {
      title: this.form.title.trim(),
      category: this.form.category.trim() || undefined,
      intensity: this.form.intensity,
      roomId: this.form.roomId,
      trainerId: this.form.trainerId,
      personalTraining: this.form.personalTraining,
      startTime,
      endTime,
      capacity: Number(this.form.capacity),
      description: this.form.description.trim() || undefined
    };

    const obs: Observable<ScheduleDto | ScheduleDto[]> = editing
      ? this.gymApi.updateSchedule(editing.id, payload, this.scope)
      : this.repeat
        ? this.gymApi.createWeeklySchedules(payload, this.daysOfWeek, this.repeatUntil)
        : this.gymApi.createSchedule(payload);

    obs.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: result => {
        this.modalOpen.set(false);
        this.toast.success(Array.isArray(result)
          ? this.i18n.t('schedule.createdCount', { count: result.length })
          : this.i18n.t(editing ? 'schedule.toastUpdated' : 'schedule.toastCreated'));
        this.loadSchedules();
      },
      error: (err) => {
        if (err?.error?.message) {
          this.modalError.set(err.error.message);
        } else {
          this.modalErrorKey.set('schedule.conflictFallbackError');
        }
      }
    });
  }

  askCancel(s: ScheduleDto): void {
    this.cancellingSchedule.set(s);
    this.cancelDialogOpen.set(true);
  }

  confirmCancel(): void {
    const target = this.cancellingSchedule();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .cancelSchedule(target.id)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.cancelDialogOpen.set(false);
          this.toast.success(this.i18n.t('schedule.toastCancelled'));
          this.loadSchedules();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.cancelFailed'), err?.error?.message || this.i18n.t('notification.cancelFailed'))
      });
  }

  statusLabel(s: ScheduleStatus): string {
    if (s === 'SCHEDULED') return this.i18n.t('schedule.statusScheduled');
    if (s === 'COMPLETED') return this.i18n.t('schedule.statusCompleted');
    return this.i18n.t('schedule.statusCancelled');
  }

  statusClass(s: ScheduleStatus): string {
    if (s === 'SCHEDULED') return 'gp-badge-info';
    if (s === 'COMPLETED') return 'gp-badge-success';
    return 'gp-badge-danger';
  }

  private toInputLocal(d: Date): string {
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }
}
