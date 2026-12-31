import { AuthService } from '../../../core/services/auth.service';
import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { collectPages, GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  MemberDto,
  MembershipDto,
  MembershipStatus,
  PackageDto
} from '../../../core/models/api.models';
import { catchError, finalize, forkJoin, map, of, Subscription, switchMap } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

@Component({
  selector: 'app-membership-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './membership-management.component.html'
})
export class MembershipManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);
  readonly auth = inject(AuthService);

  readonly decision = signal<'cancel' | 'reject' | 'freeze'>('cancel');

  canFreeze(item: MembershipDto): boolean {
    return this.auth.isAdmin() && item.status === 'ACTIVE' && !!item.validForUse &&
      !item.cancellationRequestedAt && !item.refundStatus && !item.frozenUntil && item.durationDays >= 90;
  }

  items = signal<MembershipDto[]>([]);
  members = signal<MemberDto[]>([]);
  packages = signal<PackageDto[]>([]);

  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);
  readonly cancellationCount = signal<number | null>(null);

  keyword = '';
  statusFilter: MembershipStatus | 'CANCELLATION_REQUESTED' | '' = '';

  modalOpen = signal(false);
  modalMode = signal<'create' | 'renew'>('create');
  renewingItem = signal<MembershipDto | null>(null);
  formMemberId: number | null = null;
  formPackageId: number | null = null;
  formNotes = '';

  cancelDialogOpen = signal(false);
  cancellingItem = signal<MembershipDto | null>(null);

  constructor() {
    watchGymChanges(() => {
      if (this.listRequest && !this.listRequest.closed) return false;
      if (this.modalOpen() || this.cancelDialogOpen() || this.submitting()) return false;
      return this.loadMemberships(true);
    });
  }

  ngOnInit(): void {
    this.loadMemberships();
  }

  private readonly destroyRef = inject(DestroyRef);
  private packageLookup?: Subscription;
  private listRequest?: Subscription;

  loadLookups(renewing?: MembershipDto): void {
    collectPages(page => this.gymApi.getMembers({ page, size: 100 })).subscribe({
      next: rows => this.members.set(rows.filter(m => m.eligible !== false)),
      error: () => this.toast.error(this.i18n.t('membership.errorFallback'))
    });
    this.packageLookup?.unsubscribe();
    this.packages.set([]);
    this.packageLookup = collectPages(page => this.gymApi.getPackages({ status: 'ACTIVE', page, size: 100 })).pipe(
      switchMap(rows => {
        if (!renewing || rows.some(p => p.id === renewing.packageId)) return of(rows);
        return this.gymApi.getPackageById(renewing.packageId).pipe(
          map(p => p.status === 'ACTIVE' ? [p, ...rows] : rows),
          catchError(() => {
            this.toast.warning(this.i18n.t('memberPay.notForSale'));
            return of(rows);
          })
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: rows => {
        this.packages.set(rows);
        if (renewing && !rows.some(p => p.id === renewing.packageId)) this.formPackageId = null;
      },
      error: () => this.toast.error(this.i18n.t('membership.errorFallback'))
    });
  }

  loadMemberships(quiet = false): void {
    this.listRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    const keyword = this.keyword.trim() || undefined;
    const status = this.statusFilter;
    const requestsOnly = status === 'CANCELLATION_REQUESTED';
    const useListCount = requestsOnly && !keyword;
    const count = this.auth.isAdmin() && !useListCount
      ? this.gymApi.getMemberships({ cancellationRequested: true, page: 0, size: 1 }).pipe(
          map(page => page.totalElements), catchError(() => of(null)))
      : of(null);
    const list = this.gymApi.getMemberships({
      keyword,
      status: requestsOnly ? 'ACTIVE' : status || undefined,
      cancellationRequested: requestsOnly || undefined,
      page: this.page(),
      size: this.size
    });
    this.listRequest = forkJoin({ list, count })
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ list: res, count }) => {
          this.cancellationCount.set(useListCount ? res.totalElements : count);
          this.items.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => {
          this.error.set(err?.error?.message || this.i18n.t('membership.errorFallback'));
        }
      });
  }

  search(): void {
    this.page.set(0);
    this.loadMemberships();
  }

  toggleCancellations(): void {
    this.statusFilter = this.statusFilter === 'CANCELLATION_REQUESTED' && !this.keyword.trim()
      ? '' : 'CANCELLATION_REQUESTED';
    this.keyword = '';
    this.search();
  }

  onPageChange(next: number): void {
    this.page.set(next);
    this.loadMemberships();
  }

  openCreateModal(): void {
    this.loadLookups();
    this.modalMode.set('create');
    this.renewingItem.set(null);
    this.formMemberId = null;
    this.formPackageId = null;
    this.formNotes = '';
    this.modalOpen.set(true);
  }

  openRenewModal(item: MembershipDto): void {
    if (!this.isExpiredMembership(item) || !item.startDate) return;
    this.modalMode.set('renew');
    this.renewingItem.set(item);
    this.formMemberId = item.memberId;
    this.formPackageId = item.packageId;
    this.loadLookups(item);
    this.formNotes = '';
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) {
      this.modalOpen.set(false);
    }
  }

  submitModal(): void {
    if (this.members().some(m => m.id === this.formMemberId && m.hasActiveMembership)) {
      this.toast.warning(this.i18n.t('memberPay.existingPlan'));
      return;
    }
    if (this.modalMode() === 'create') {
      if (!this.formMemberId || !this.formPackageId) {
        this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.selectMemberAndPackage'));
        return;
      }
      this.submitting.set(true);
      this.gymApi
        .createMembership({
          memberId: this.formMemberId,
          packageId: this.formPackageId,
          notes: this.formNotes.trim() || undefined
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('membership.toastCreatedTitle'), this.i18n.t('membership.toastCreatedMsg'));
            this.loadMemberships();
          },
          error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
        });
    } else if (this.renewingItem() && this.formPackageId) {
      const id = this.renewingItem()!.id;
      const body = { packageId: this.formPackageId, notes: this.formNotes.trim() || undefined };
      this.submitting.set(true);
      this.gymApi.renewMembership(id, body)
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('membership.toastRenewedTitle'),
              this.i18n.t('membership.toastRenewedMsg'));
            this.loadMemberships();
          },
          error: (err) => this.toast.error(this.i18n.t('membership.toastRenewError'), err?.error?.message || this.i18n.t('membership.toastRenewError'))
        });
    }
  }

  askCancel(item: MembershipDto, decision: 'cancel' | 'reject' | 'freeze' = 'cancel'): void {
    this.decision.set(decision);
    this.cancellingItem.set(item);
    this.cancelDialogOpen.set(true);
  }

  confirmCancel(reason: string): void {
    const target = this.cancellingItem();
    if (!target || this.submitting()) return;
    const action = this.decision();
    if (action === 'freeze' && (!Number.isInteger(Number(reason)) || Number(reason) < 1 || Number(reason) > 30 || !this.canFreeze(target))) {
      this.toast.error(this.i18n.t('memberPay.freezeDays'));
      return;
    }
    this.submitting.set(true);
    const request = action === 'freeze' ? this.gymApi.freezeMembership(target.id, Number(reason))
      : action === 'reject' ? this.gymApi.rejectCancellation(target.id, reason.trim())
      : this.gymApi.cancelMembership(target.id, reason || undefined);
    request
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.cancelDialogOpen.set(false);
          this.toast.success(this.i18n.t('payment.actionDone'));
          if (this.statusFilter === 'CANCELLATION_REQUESTED' && this.items().length === 1 && this.page() > 0) {
            this.page.update(page => page - 1);
          }
          this.loadMemberships();
        },
        error: (err) => {
          this.toast.error(this.i18n.t('notification.cancelFailed'), err?.error?.message || this.i18n.t('notification.cancelFailed'));
          this.cancelDialogOpen.set(false);
          this.loadMemberships();
        }
      });
  }

  isExpiredMembership(item: MembershipDto, today = this.i18n.todayIsoDate()): boolean {
    if (item.status === 'EXPIRED') {
      return true;
    }
    return item.status === 'ACTIVE' && !!item.endDate && item.endDate < today;
  }

  isFutureActiveMembership(item: MembershipDto, today = this.i18n.todayIsoDate()): boolean {
    return (
      item.status === 'ACTIVE' &&
      !this.isExpiredMembership(item, today) &&
      !!item.startDate &&
      item.startDate > today
    );
  }

  canCancel(item: MembershipDto, today = this.i18n.todayIsoDate()): boolean {
    if (item.status === 'PENDING') {
      return true;
    }
    return item.status === 'ACTIVE' && item.refundStatus !== 'REFUND_PENDING' && !this.isExpiredMembership(item, today)
      && !!item.cancellationRequestedAt && this.auth.isAdmin();
  }

  statusLabel(item: MembershipDto, today?: string): string {
    return this.i18n.membershipStatus(item, today);
  }

  statusBadgeClass(item: MembershipDto, today = this.i18n.todayIsoDate()): string {
    if (this.isExpiredMembership(item, today)) return 'gp-badge-neutral';
    if (this.isFutureActiveMembership(item, today) ||
        (item.status === 'ACTIVE' && item.frozenUntil && item.frozenUntil >= today)) return 'gp-badge-info';
    if (item.status === 'ACTIVE') return 'gp-badge-success';
    if (item.status === 'PENDING') return 'gp-badge-warning';
    if (item.status === 'EXPIRED') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }
}
