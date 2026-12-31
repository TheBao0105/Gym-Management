import { CommonModule } from '@angular/common';
import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { FormsModule, NgForm } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Observable, Subscription } from 'rxjs';
import { PtAttendee, PtLesson, PtOverview, PtSettings, TrainerDto, UserDto } from '../../core/models/api.models';
import { AuthService } from '../../core/services/auth.service';
import { I18nService } from '../../core/services/i18n.service';
import { WorkWindow, collectPages, GymApiService, toLocalIsoDateTime, watchGymChanges } from '../../core/services/gym-api.service';
import { ToastService } from '../../core/services/toast.service';

@Component({
  selector: 'app-trainer-portal',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './trainer-portal.component.html',
  styleUrl: './trainer-portal.component.scss'
})
export class TrainerPortalComponent implements OnInit {
  readonly i18n = inject(I18nService);
  readonly auth = inject(AuthService);
  readonly admin = this.auth.isAdmin();
  private readonly query = inject(ActivatedRoute, { optional: true })?.snapshot.queryParamMap;
  private readonly api = inject(GymApiService);
  private readonly toast = inject(ToastService);
  private readonly destroy = inject(DestroyRef);
  private request?: Subscription;
  private userRequest?: Subscription;
  readonly trainers = signal<TrainerDto[]>([]);
  readonly users = signal<UserDto[]>([]);
  readonly data = signal<PtOverview | null>(null);
  readonly error = signal('');
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly month = signal(toLocalIsoDateTime(new Date()).slice(0, 7));
  readonly section = signal<'calendar' | 'history' | 'packages' | 'pay' | 'profile' | 'settings'>('calendar');
  readonly selected = signal<{ lesson: PtLesson; attendee: PtAttendee } | null>(null);
  readonly modal = signal<'report' | 'packages' | null>(null);
  get modalTitles() {
    return {
      report: this.i18n.t('ptPortal.confirmPTOutcome'),
      packages: this.i18n.t('ptPortal.assignPackages')
    };
  }
  readonly modalError = signal('');
  readonly now = signal(new Date().getTime());
  readonly lessons = computed(() => (this.data()?.lessons ?? []).filter(lesson => {
    const historical = this.finished(lesson) || lesson.status !== 'SCHEDULED';
    if (this.section() === 'history') return historical;
    return !historical || (!this.admin && lesson.personalTraining && this.finished(lesson)
      && lesson.attendees.some(b => b.status === 'BOOKED' && b.report !== 'NO_SHOW'));
  }));
  readonly assignedPackages = computed(() => this.data()?.packages.filter(p => p.assigned) ?? []);
  readonly packageRoster = computed(() => {
    type Student = { name: string; code: string; sessions: number };
    const groups = new Map<string, { name: string; students: Map<string, Student> }>();
    for (const lesson of this.data()?.lessons ?? []) {
      if (!lesson.personalTraining || lesson.status === 'CANCELLED') continue;
      for (const booking of lesson.attendees) {
        if (booking.status === 'CANCELLED' || !booking.packageName) continue;
        const key = booking.packageId + ':' + booking.packageName;
        const group = groups.get(key) ?? { name: booking.packageName, students: new Map<string, Student>() };
        const code = booking.memberCode;
        const student = group.students.get(code) ?? { name: booking.memberName, code, sessions: 0 };
        student.sessions++;
        group.students.set(code, student);
        groups.set(key, group);
      }
    }
    return Array.from(groups, ([key, g]) => ({ key, name: g.name, students: [...g.students.values()] }));
  });
  readonly paidSessions = computed(() => this.data()?.lessons.flatMap(lesson =>
    lesson.attendees.filter(b => b.sessionPay != null).map(attendee => ({ lesson, attendee }))) ?? []);
  readonly work = signal<WorkWindow[]>([]);
  readonly editingHours = signal(false);
  weekday = 1;
  shiftFrom = '08:00';
  shiftTo = '17:00';
  leaveFrom = '';
  leaveTo = '';

  openSettings(): void {
    if (!this.admin || !this.trainerId) return;
    this.section.set('settings');
    this.loadHours();
    this.loadUsers();
  }

  private loadUsers(): void {
    this.userRequest?.unsubscribe();
    this.userRequest = collectPages(page => this.api.getUsers({ role: 'TRAINER', page, size: 100 }))
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: users => this.users.set(users),
        error: err => this.toast.error(err.error?.message || this.i18n.t('ptPortal.couldNotLoadTrainers'))
      });
  }

  loadHours(change?: WorkWindow | number): void {
    const trainer = this.trainerId;
    if (!trainer || !this.admin) return;
    this.editingHours.set(true);
    this.api.workHours(trainer, change).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: hours => {
        this.editingHours.set(false);
        if (trainer === this.trainerId) this.work.set(hours);
      },
      error: err => {
        this.editingHours.set(false);
        this.toast.error(err.error?.message || this.i18n.t('schedule.errorFallback'));
      }
    });
  }

  addHours(): void {
    this.loadHours(this.weekday ? { weekday: this.weekday, start: '2000-01-01T' + this.shiftFrom,
        end: '2000-01-01T' + this.shiftTo }
      : { weekday: null, start: this.leaveFrom, end: this.leaveTo });
  }

  trainerId?: number;
  settings!: PtSettings;
  allPackages = true;
  selectedPackageIds = new Set<number>();
  outcome: 'COMPLETED' | 'NO_SHOW' | 'TRAINER_ABSENT' = 'COMPLETED';
  reason = '';

  constructor() {
    watchGymChanges(() => {
      this.now.set(Date.now());
      if (this.busy() || this.loading()) return false;
      if (this.modal()) return false;
      if (this.section() === 'settings' || this.section() === 'profile') return;
      return this.load(true);
    });
  }

  ngOnInit(): void {
    if (!this.admin) return this.load();
    this.loading.set(true);
    collectPages(page => this.api.getTrainers({ page, size: 100 }))
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: trainers => {
        this.trainers.set(trainers);
        const requested = trainers.find(t => t.id === Number(this.query?.get('trainerId')));
        const month = this.query?.get('month');
        this.trainerId = requested?.id ?? trainers[0]?.id;
        if (requested && month && /^\d{4}-(0[1-9]|1[0-2])$/.test(month)) {
          this.month.set(month);
          this.section.set('history');
        }
        this.loading.set(false);
        if (this.trainerId) this.load();
        else this.error.set(this.i18n.t('ptPortal.createATrainerProfileFirst'));
      },
      error: err => {
        this.loading.set(false);
        this.error.set(err.error?.message || this.i18n.t('ptPortal.couldNotLoadTrainers'));
      }
    });
  }

  load(quiet = false): void {
    if (!this.month() || (this.admin && !this.trainerId)) return;
    this.request?.unsubscribe();
    this.loading.set(true);
    if (!quiet) {
      this.data.set(null);
      this.work.set([]);
      if (this.admin && this.section() === 'settings') this.loadHours();
    }
    this.request = this.api.getPtOverview(this.month(), this.trainerId)
      .pipe(takeUntilDestroyed(this.destroy), finalize(() => this.loading.set(false)))
      .subscribe({
        next: data => {
          this.error.set('');
          this.data.set(data);
          this.now.set(Date.now());
          this.settings = { userId: data.userId, sessionRate: data.sessionRate };
        },
        error: err => {
          this.data.set(null);
          this.error.set(err.error?.message || this.i18n.t('ptPortal.cannotLoadTheTeachingSchedulePle'));
        }
      });
  }

  changeMonth(delta: number): void {
    const date = new Date(this.month() + '-01T12:00');
    date.setMonth(date.getMonth() + delta);
    this.month.set(toLocalIsoDateTime(date).slice(0, 7));
    this.load();
  }

  finished(s: PtLesson): boolean {
    return new Date(s.endTime).getTime() <= this.now() && s.status !== 'CANCELLED';
  }

  lessonState(s: PtLesson): string {
    if (s.status === 'CANCELLED') return 'cancelled';
    if (s.status === 'COMPLETED') return 'completed';
    if (this.finished(s)) return s.attendees.length ? 'pending' : 'ended';
    if (new Date(s.startTime).getTime() <= this.now()) {
      if (s.personalTraining && s.attendees.some(b => b.status === 'BOOKED' && !b.hasCheckIn)) return 'awaitingCheckIn';
      return 'ongoing';
    }
    return s.attendees.length ? 'reserved' : 'open';
  }

  canRecordAttendance(attendee: PtAttendee): boolean {
    return attendee.status === 'BOOKED' && (this.admin ? !attendee.missingPtTerms : !attendee.report);
  }

  canComplete(attendee: PtAttendee): boolean {
    return this.admin ? !!attendee.hasCheckOut : !!attendee.hasCheckIn;
  }

  openAttendance(lesson: PtLesson, attendee: PtAttendee, outcome: 'COMPLETED' | 'NO_SHOW' | 'TRAINER_ABSENT'): void {
    if (!this.finished(lesson) || (outcome === 'COMPLETED' && !this.canComplete(attendee))) return;
    if (outcome === 'TRAINER_ABSENT' ? !this.admin : !this.canRecordAttendance(attendee)) return;
    this.selected.set({ lesson, attendee });
    this.reason = '';
    this.outcome = outcome;
    this.modal.set('report');
  }

  close(): void {
    this.modal.set(null);
    this.modalError.set('');
    this.selected.set(null);
    this.reason = '';
  }

  private submit<T>(request: Observable<T>, onSuccess: (value: T) => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.modalError.set('');
    request.pipe(takeUntilDestroyed(this.destroy), finalize(() => this.busy.set(false))).subscribe({
      next: onSuccess,
      error: err => {
        const message = err.error?.message || this.i18n.t('ptPortal.couldNotConfirmCheckBeforeContin');
        if (this.modal()) this.modalError.set(message);
        else this.toast.error(message);
      }
    });
  }

  private saved(message: string): void {
    this.close();
    this.toast.success(message);
    this.load(true);
  }

  changePassword(form: NgForm): void {
    if (this.admin || form.invalid) return;
    const { currentPassword, newPassword, confirmation } = form.value;
    if (newPassword !== confirmation) {
      this.toast.warning(this.i18n.t('profileForm.passwordConfirmationDoesNotMatch'));
      return;
    }
    this.submit(this.auth.changePassword(currentPassword, newPassword), () => {
      form.resetForm();
      this.toast.success(this.i18n.t('profileForm.passwordChanged'));
    });
  }

  openPackages(): void {
    const overview = this.data();
    if (!this.admin || !overview) return;
    this.allPackages = overview.allPackages;
    this.selectedPackageIds = new Set(this.assignedPackages().map(p => p.id));
    this.modal.set('packages');
  }

  togglePackage(id: number): void {
    if (this.selectedPackageIds.has(id)) this.selectedPackageIds.delete(id);
    else this.selectedPackageIds.add(id);
  }

  savePackages(): void {
    if (!this.admin || !this.trainerId || this.modal() !== 'packages') return;
    const ids = this.allPackages ? [] : [...this.selectedPackageIds];
    this.submit(this.api.setPtPackages(this.trainerId, this.allPackages, ids),
      () => this.saved(this.i18n.t('ptPortal.packagesSaved')));
  }

  saveSettings(): void {
    const rate = this.settings.sessionRate;
    if (!this.admin || !this.trainerId) return;
    if (rate === null || !Number.isSafeInteger(rate) || rate < 0) {
      this.toast.warning(this.i18n.t('ptPortal.invalidRate'));
      return;
    }
    this.submit(this.api.setPtSettings(this.trainerId, this.settings),
      () => {
        this.loadUsers();
        this.saved(this.i18n.t('ptPortal.trainerSettingsSaved'));
      });
  }

  report(): void {
    const attendee = this.selected()?.attendee;
    if (!attendee || (this.outcome === 'COMPLETED' && !this.canComplete(attendee))) return;
    if (this.outcome === 'TRAINER_ABSENT') {
      if (this.admin && this.reason.trim()) {
        this.submit(this.api.trainerAbsent(attendee.bookingId, this.reason.trim()),
          () => this.saved(this.i18n.t('ptPortal.outcomeSaved')));
      }
      return;
    }
    if (!this.canRecordAttendance(attendee) || (this.admin && !this.reason.trim())) return;
    this.submit(this.api.ptAttendance(attendee.bookingId, this.admin ? 'verify' : 'report',
      this.outcome, this.admin ? this.reason : undefined), () => this.saved(this.admin ? this.i18n.t('ptPortal.outcomeSaved') : this.i18n.t('ptPortal.reportSubmitted')));
  }
}
