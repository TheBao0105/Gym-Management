import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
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
import { finalize } from 'rxjs';

@Component({
  selector: 'app-membership-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './membership-management.component.html',
  styleUrl: './membership-management.component.scss'
})
export class MembershipManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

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

  keyword = '';
  statusFilter: MembershipStatus | '' = '';

  modalOpen = signal(false);
  modalMode = signal<'create' | 'renew'>('create');
  renewingItem = signal<MembershipDto | null>(null);
  formMemberId: number | null = null;
  formPackageId: number | null = null;
  formNotes = '';

  cancelDialogOpen = signal(false);
  cancellingItem = signal<MembershipDto | null>(null);

  ngOnInit(): void {
    this.loadMemberships();
    this.loadLookups();
  }

  loadLookups(): void {
    this.gymApi.getMembers({ page: 0, size: 100 }).subscribe({
      next: (res) => this.members.set(res.content || [])
    });
    this.gymApi.getPackages({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({
      next: (res) => this.packages.set(res.content || [])
    });
  }

  loadMemberships(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getMemberships({
        keyword: this.keyword.trim() || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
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

  onPageChange(next: number): void {
    this.page.set(next);
    this.loadMemberships();
  }

  openCreateModal(): void {
    this.modalMode.set('create');
    this.renewingItem.set(null);
    this.formMemberId = null;
    this.formPackageId = null;
    this.formNotes = '';
    this.modalOpen.set(true);
  }

  openRenewModal(item: MembershipDto): void {
    this.modalMode.set('renew');
    this.renewingItem.set(item);
    this.formMemberId = item.memberId;
    this.formPackageId = item.packageId;
    this.formNotes = '';
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) {
      this.modalOpen.set(false);
    }
  }

  submitModal(): void {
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
    } else if (this.renewingItem()) {
      this.submitting.set(true);
      this.gymApi
        .renewMembership(this.renewingItem()!.id, {
          packageId: this.formPackageId || undefined,
          notes: this.formNotes.trim() || undefined
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('membership.toastRenewedTitle'), this.i18n.t('membership.toastRenewedMsg'));
            this.loadMemberships();
          },
          error: (err) => this.toast.error(this.i18n.t('membership.toastRenewError'), err?.error?.message || this.i18n.t('membership.toastRenewError'))
        });
    }
  }

  askCancel(item: MembershipDto): void {
    this.cancellingItem.set(item);
    this.cancelDialogOpen.set(true);
  }

  confirmCancel(reason: string): void {
    const target = this.cancellingItem();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .cancelMembership(target.id, reason || undefined)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.cancelDialogOpen.set(false);
          this.toast.success(
            this.i18n.t('membership.toastCancelledTitle'),
            this.i18n.t('membership.toastCancelledMsg', { pkg: target.packageName })
          );
          this.loadMemberships();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.cancelFailed'), err?.error?.message || this.i18n.t('notification.cancelFailed'))
      });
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

  isExpiredMembership(item: MembershipDto, today: string = this.todayIsoDate()): boolean {
    if (item.status === 'EXPIRED') {
      return true;
    }
    return item.status === 'ACTIVE' && !!item.endDate && item.endDate < today;
  }

  isFutureActiveMembership(item: MembershipDto, today: string = this.todayIsoDate()): boolean {
    return (
      item.status === 'ACTIVE' &&
      !this.isExpiredMembership(item, today) &&
      !!item.startDate &&
      item.startDate > today
    );
  }

  canCancel(item: MembershipDto, today: string = this.todayIsoDate()): boolean {
    if (item.status === 'PENDING') {
      return true;
    }
    return item.status === 'ACTIVE' && !this.isExpiredMembership(item, today);
  }

  statusLabel(item: MembershipDto, today: string = this.todayIsoDate()): string {
    if (this.isExpiredMembership(item, today)) {
      return this.i18n.t('membership.statusExpired');
    }
    if (this.isFutureActiveMembership(item, today)) {
      return this.i18n.t('membership.statusFutureRenewal');
    }
    const map: Record<MembershipStatus, string> = {
      ACTIVE: this.i18n.t('membership.statusActive'),
      PENDING: this.i18n.t('membership.statusPending'),
      EXPIRED: this.i18n.t('membership.statusExpired'),
      CANCELLED: this.i18n.t('membership.statusCancelled')
    };
    return map[item.status] || item.status;
  }

  statusBadgeClass(item: MembershipDto, today: string = this.todayIsoDate()): string {
    if (this.isExpiredMembership(item, today)) return 'gp-badge-neutral';
    if (this.isFutureActiveMembership(item, today)) return 'gp-badge-info';
    if (item.status === 'ACTIVE') return 'gp-badge-success';
    if (item.status === 'PENDING') return 'gp-badge-warning';
    if (item.status === 'EXPIRED') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }
}
