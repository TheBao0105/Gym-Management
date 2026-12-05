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
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'membership.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'membership.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" (click)="openCreateModal()">
          {{ 'membership.addBtn' | t }}
        </button>
      </div>

      <!-- Toolbar -->
      <div class="gp-card gp-card-pad" style="margin-bottom: 18px;">
        <div class="gp-toolbar">
          <div class="gp-search-box">
            <input
              type="text"
              class="gp-input"
              [(ngModel)]="keyword"
              (keyup.enter)="search()"
              [placeholder]="'membership.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 190px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="ACTIVE">{{ 'membership.statusActiveOpt' | t }}</option>
            <option value="PENDING">{{ 'membership.statusPendingOpt' | t }}</option>
            <option value="EXPIRED">{{ 'membership.statusExpiredOpt' | t }}</option>
            <option value="CANCELLED">{{ 'membership.statusCancelledOpt' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'membership.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'membership.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadMemberships()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && items().length === 0">
        <h3>{{ 'membership.emptyTitle' | t }}</h3>
        <p>{{ 'membership.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && items().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'membership.colMember' | t }}</th>
                <th>{{ 'membership.colPackage' | t }}</th>
                <th>{{ 'membership.colPrice' | t }}</th>
                <th>{{ 'membership.colValidity' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let m of items()">
                <td>
                  <div class="gp-cell-title">{{ m.memberName }}</div>
                  <div class="gp-cell-sub mono">{{ m.memberCode }} · {{ m.memberEmail }}</div>
                </td>
                <td>
                  <div class="gp-cell-title">{{ m.packageName }}</div>
                  <div class="gp-cell-sub">{{ m.packageCode }} · {{ m.durationDays }} {{ 'common.days' | t }}</div>
                </td>
                <td class="tabular-nums">{{ m.priceAtPurchase | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</td>
                <td class="tabular-nums">
                  <div *ngIf="m.startDate || m.endDate">{{ m.startDate || '—' }} → {{ m.endDate || '—' }}</div>
                  <div *ngIf="!m.startDate && !m.endDate" class="gp-cell-sub">{{ 'membership.notActivated' | t }}</div>
                </td>
                <td>
                  <span class="gp-badge" [ngClass]="statusBadgeClass(m)">
                    {{ statusLabel(m) }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions">
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      *ngIf="m.status === 'ACTIVE' || m.status === 'EXPIRED'"
                      (click)="openRenewModal(m)"
                    >
                      {{ 'membership.renewBtn' | t }}
                    </button>
                    <button
                      type="button"
                      class="btn btn-danger btn-sm"
                      *ngIf="canCancel(m)"
                      (click)="askCancel(m)"
                    >
                      {{ 'membership.cancelBtn' | t }}
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <app-pagination
          [page]="page()"
          [size]="size"
          [totalElements]="totalElements()"
          [totalPages]="totalPages()"
          (pageChange)="onPageChange($event)"
        ></app-pagination>
      </div>

      <!-- Create / Renew Modal -->
      <div class="gp-modal-backdrop" *ngIf="modalOpen()" (click)="closeModal()">
        <div class="gp-modal" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ (modalMode() === 'create' ? 'membership.createModalTitle' : 'membership.renewModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModal()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <div class="gp-field" *ngIf="modalMode() === 'create'">
              <label class="gp-label">{{ 'membership.memberLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="formMemberId" name="formMemberId">
                <option [ngValue]="null">{{ 'membership.selectMemberOpt' | t }}</option>
                <option *ngFor="let mb of members()" [ngValue]="mb.id">
                  {{ mb.memberCode }} — {{ mb.fullName }} ({{ mb.email }})
                </option>
              </select>
            </div>

            <div class="gp-alert gp-alert-info" *ngIf="modalMode() === 'renew' && renewingItem()">
              {{ 'membership.renewingForPrefix' | t }} <strong>{{ renewingItem()!.memberName }}</strong> ({{ renewingItem()!.memberCode }})
            </div>

            <div class="gp-field">
              <label class="gp-label">{{ 'member.selectPackageLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="formPackageId" name="formPackageId">
                <option [ngValue]="null">{{ 'member.selectPackageOpt' | t }}</option>
                <option *ngFor="let pkg of packages()" [ngValue]="pkg.id">
                  {{ pkg.name }} — {{ pkg.price | number:'1.0-0' }} {{ 'common.currencySymbol' | t }} ({{ pkg.durationDays }} {{ 'common.days' | t }})
                </option>
              </select>
            </div>

            <div class="gp-field">
              <label class="gp-label">{{ 'common.notes' | t }}</label>
              <textarea class="gp-textarea" rows="2" [(ngModel)]="formNotes" name="formNotes" [placeholder]="'membership.internalNotesPlaceholder' | t"></textarea>
            </div>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModal()" [disabled]="submitting()">{{ 'common.cancel' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="submitModal()" [disabled]="submitting()">
              {{ (submitting() ? 'common.processing' : (modalMode() === 'create' ? 'membership.createPendingBtn' : 'membership.createRenewBtn')) | t }}
            </button>
          </div>
        </div>
      </div>

      <!-- Cancel Confirm Dialog -->
      <app-confirm-dialog
        [open]="cancelDialogOpen()"
        [title]="'membership.cancelDialogTitle' | t"
        [message]="'membership.cancelDialogMsg' | t: { pkg: cancellingItem()?.packageName || '', member: cancellingItem()?.memberName || '' }"
        [confirmText]="'common.confirmCancel' | t"
        variant="danger"
        [showReasonInput]="true"
        [reasonLabel]="'membership.cancelReasonLabel' | t"
        [loading]="submitting()"
        (cancelled)="cancelDialogOpen.set(false)"
        (confirmed)="confirmCancel($event)"
      ></app-confirm-dialog>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; }
    .text-right { text-align: right; }
  `]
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
