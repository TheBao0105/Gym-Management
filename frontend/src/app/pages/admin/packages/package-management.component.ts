import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  PackageCategory,
  PackageDto,
  PackageStatus
} from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-package-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'package.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'package.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" *ngIf="auth.isAdmin()" (click)="openCreateModal()">
          {{ 'package.addBtn' | t }}
        </button>
      </div>

      <!-- Filter -->
      <div class="gp-card gp-card-pad" style="margin-bottom: 18px;">
        <div class="gp-toolbar">
          <div class="gp-search-box">
            <input
              type="text"
              class="gp-input"
              [(ngModel)]="keyword"
              (keyup.enter)="search()"
              [placeholder]="'package.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 170px;" [(ngModel)]="categoryFilter" (change)="search()">
            <option value="">{{ 'package.allCategories' | t }}</option>
            <option value="BASIC">BASIC</option>
            <option value="SILVER">SILVER</option>
            <option value="GOLD">GOLD</option>
            <option value="DIAMOND">DIAMOND</option>
            <option value="PT_ONLY">PT_ONLY</option>
          </select>
          <select class="gp-select" style="width: 170px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="ACTIVE">{{ 'package.statusActiveOpt' | t }}</option>
            <option value="INACTIVE">{{ 'package.statusInactiveOpt' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.filter' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'package.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'package.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadPackages()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && packages().length === 0">
        <h3>{{ 'package.emptyTitle' | t }}</h3>
        <p>{{ 'package.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && packages().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'package.colCode' | t }}</th>
                <th>{{ 'package.colName' | t }}</th>
                <th>{{ 'package.colCategory' | t }}</th>
                <th>{{ 'package.colPrice' | t }}</th>
                <th>{{ 'package.colDuration' | t }}</th>
                <th>{{ 'package.colBenefits' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let p of packages()">
                <td class="mono">{{ p.code }}</td>
                <td>
                  <div class="gp-cell-title">
                    {{ p.name }}
                    <span class="gp-badge gp-badge-info" *ngIf="p.popular" style="margin-left:6px;">{{ 'package.popularBadge' | t }}</span>
                  </div>
                  <div class="gp-cell-sub">{{ p.description || '—' }}</div>
                </td>
                <td>
                  <span class="gp-badge gp-badge-neutral">{{ p.category || 'STANDARD' }}</span>
                </td>
                <td class="tabular-nums">
                  <strong>{{ p.price | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}</strong>
                  <div class="gp-cell-sub line-through" *ngIf="p.originalPrice">
                    {{ p.originalPrice | number:'1.0-0' }} {{ 'common.currencySymbol' | t }}
                  </div>
                </td>
                <td class="tabular-nums">{{ 'package.durationSummary' | t: { days: p.durationDays, months: p.durationMonths } }}</td>
                <td>
                  <div class="gp-cell-sub">
                    {{ 'package.ptBenefitSummary' | t: { sessions: p.ptSessionsIncluded } }} ·
                    {{ (p.allowSauna ? 'package.hasSauna' : 'package.noSauna') | t }}
                  </div>
                </td>
                <td>
                  <span class="gp-badge" [ngClass]="p.status === 'ACTIVE' ? 'gp-badge-success' : 'gp-badge-neutral'">
                    {{ (p.status === 'ACTIVE' ? 'package.statusActive' : 'package.statusInactive') | t }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions" *ngIf="auth.isAdmin()">
                    <button type="button" class="btn btn-secondary btn-sm" (click)="openEditModal(p)">{{ 'common.edit' | t }}</button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="toggleStatus(p)">
                      {{ (p.status === 'ACTIVE' ? 'package.stopSellingBtn' : 'package.startSellingBtn') | t }}
                    </button>
                    <button
                      type="button"
                      class="btn btn-danger btn-sm"
                      (click)="askDelete(p)"
                    >
                      {{ 'common.delete' | t }}
                    </button>
                  </div>
                  <span *ngIf="!auth.isAdmin()" class="gp-cell-sub">{{ 'common.viewOnly' | t }}</span>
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

      <!-- Create / Edit Modal -->
      <div class="gp-modal-backdrop" *ngIf="modalOpen()" (click)="closeModal()">
        <div class="gp-modal gp-modal-lg" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ (editingPkg() ? 'package.editModalTitle' : 'package.createModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModal()">✕</button>
          </div>
          <form (ngSubmit)="savePackage()">
            <div class="gp-modal-body">
              <div class="gp-modal-form-grid">
              <div class="gp-field" *ngIf="!editingPkg()">
                <label class="gp-label">{{ 'package.codeLabel' | t }}</label>
                <input type="text" class="gp-input mono" [(ngModel)]="form.code" name="code" placeholder="PKG-GOLD-03" required />
              </div>

              <div class="gp-field" [class.gp-col-span-2]="!!editingPkg()">
                <label class="gp-label">{{ 'package.nameLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.name" name="name" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'package.categoryLabel' | t }}</label>
                <select class="gp-select" [(ngModel)]="form.category" name="category">
                  <option value="BASIC">BASIC</option>
                  <option value="SILVER">SILVER</option>
                  <option value="GOLD">GOLD</option>
                  <option value="DIAMOND">DIAMOND</option>
                  <option value="PT_ONLY">PT_ONLY</option>
                </select>
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'package.priceLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.price" name="price" min="0" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'package.originalPriceLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.originalPrice" name="originalPrice" min="0" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'package.durationDaysLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.durationDays" name="durationDays" min="1" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'package.durationMonthsLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.durationMonths" name="durationMonths" min="1" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'package.ptSessionsLabel' | t }}</label>
                <input type="number" class="gp-input tabular-nums" [(ngModel)]="form.ptSessionsIncluded" name="ptSessionsIncluded" min="0" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'package.shortDescLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="form.description" name="description" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'package.benefitsLabel' | t }}</label>
                <textarea class="gp-textarea" rows="3" [(ngModel)]="benefitsText" name="benefitsText" [placeholder]="'package.benefitsPlaceholder' | t"></textarea>
              </div>

              <div class="gp-field gp-col-span-2 gp-checkboxes">
                <label class="gp-checkbox-row">
                  <input type="checkbox" [(ngModel)]="form.allowSauna" name="allowSauna" />
                  <span>{{ 'package.allowSaunaCheck' | t }}</span>
                </label>
                <label class="gp-checkbox-row">
                  <input type="checkbox" [(ngModel)]="form.allowGuests" name="allowGuests" />
                  <span>{{ 'package.allowGuestsCheck' | t }}</span>
                </label>
                <label class="gp-checkbox-row">
                  <input type="checkbox" [(ngModel)]="form.popular" name="popular" />
                  <span>{{ 'package.popularCheck' | t }}</span>
                </label>
              </div>
              </div>
            </div>
            <div class="gp-modal-footer">
              <button type="button" class="btn btn-secondary" (click)="closeModal()" [disabled]="submitting()">{{ 'common.cancel' | t }}</button>
              <button type="submit" class="btn btn-primary" [disabled]="submitting()">
                {{ (submitting() ? 'common.saving' : (editingPkg() ? 'common.saveChanges' : 'package.createSubmit')) | t }}
              </button>
            </div>
          </form>
        </div>
      </div>

      <app-confirm-dialog
        [open]="deleteDialogOpen()"
        [title]="'package.deleteTitle' | t"
        [message]="'package.deleteMessage' | t: { name: deletingPkg()?.name || '' }"
        [confirmText]="'package.deleteConfirm' | t"
        variant="danger"
        [loading]="submitting()"
        (cancelled)="deleteDialogOpen.set(false)"
        (confirmed)="confirmDelete()"
      ></app-confirm-dialog>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .line-through { text-decoration: line-through; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; flex-wrap: wrap; }
    .text-right { text-align: right; }
    .gp-modal-lg { max-width: 680px; }
    .gp-modal-form-grid {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 14px;
    }
    .gp-col-span-2 { grid-column: span 2; }
    .gp-checkboxes {
      display: flex;
      flex-wrap: wrap;
      gap: 16px;
    }
    .gp-checkbox-row {
      display: flex;
      align-items: center;
      gap: 7px;
      font-size: 0.875rem;
      cursor: pointer;
    }
    @media (max-width: 640px) {
      .gp-modal-form-grid { grid-template-columns: 1fr; }
      .gp-col-span-2 { grid-column: span 1; }
    }
  `]
})
export class PackageManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  packages = signal<PackageDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  categoryFilter: PackageCategory | '' = '';
  statusFilter: PackageStatus | '' = '';

  modalOpen = signal(false);
  editingPkg = signal<PackageDto | null>(null);
  deleteDialogOpen = signal(false);
  deletingPkg = signal<PackageDto | null>(null);

  form: {
    code: string;
    name: string;
    description: string;
    category: PackageCategory;
    price: number;
    originalPrice: number | null;
    durationDays: number;
    durationMonths: number;
    ptSessionsIncluded: number;
    allowSauna: boolean;
    allowGuests: boolean;
    popular: boolean;
  } = {
    code: '',
    name: '',
    description: '',
    category: 'GOLD',
    price: 1200000,
    originalPrice: null,
    durationDays: 30,
    durationMonths: 1,
    ptSessionsIncluded: 0,
    allowSauna: false,
    allowGuests: false,
    popular: false
  };
  benefitsText = '';

  ngOnInit(): void {
    this.loadPackages();
  }

  loadPackages(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getPackages({
        keyword: this.keyword.trim() || undefined,
        category: this.categoryFilter || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.packages.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('package.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadPackages();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadPackages();
  }

  openCreateModal(): void {
    this.editingPkg.set(null);
    this.form = {
      code: '',
      name: '',
      description: '',
      category: 'GOLD',
      price: 1200000,
      originalPrice: null,
      durationDays: 30,
      durationMonths: 1,
      ptSessionsIncluded: 0,
      allowSauna: false,
      allowGuests: false,
      popular: false
    };
    this.benefitsText = '';
    this.modalOpen.set(true);
  }

  openEditModal(p: PackageDto): void {
    this.editingPkg.set(p);
    this.form = {
      code: p.code,
      name: p.name,
      description: p.description || '',
      category: p.category || 'GOLD',
      price: p.price,
      originalPrice: p.originalPrice,
      durationDays: p.durationDays,
      durationMonths: p.durationMonths,
      ptSessionsIncluded: p.ptSessionsIncluded || 0,
      allowSauna: p.allowSauna,
      allowGuests: p.allowGuests,
      popular: p.popular
    };
    this.benefitsText = (p.benefits || []).join('\n');
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) this.modalOpen.set(false);
  }

  savePackage(): void {
    if (!this.form.name.trim() || (!this.editingPkg() && !this.form.code.trim())) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.packageCodeAndNameRequired'));
      return;
    }

    const benefits = this.benefitsText
      .split('\n')
      .map((s) => s.trim())
      .filter(Boolean);

    this.submitting.set(true);
    const editing = this.editingPkg();
    if (editing) {
      this.gymApi
        .updatePackage(editing.id, {
          name: this.form.name.trim(),
          description: this.form.description.trim() || null,
          benefits,
          price: Number(this.form.price),
          originalPrice: this.form.originalPrice ? Number(this.form.originalPrice) : null,
          durationDays: Number(this.form.durationDays),
          durationMonths: Number(this.form.durationMonths),
          category: this.form.category,
          ptSessionsIncluded: Number(this.form.ptSessionsIncluded || 0),
          allowSauna: this.form.allowSauna,
          allowGuests: this.form.allowGuests,
          popular: this.form.popular
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('package.toastUpdated'));
            this.loadPackages();
          },
          error: (err) => this.toast.error(this.i18n.t('member.toastUpdateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    } else {
      this.gymApi
        .createPackage({
          code: this.form.code.trim(),
          name: this.form.name.trim(),
          description: this.form.description.trim() || undefined,
          benefits,
          price: Number(this.form.price),
          originalPrice: this.form.originalPrice ? Number(this.form.originalPrice) : undefined,
          durationDays: Number(this.form.durationDays),
          durationMonths: Number(this.form.durationMonths),
          category: this.form.category,
          ptSessionsIncluded: Number(this.form.ptSessionsIncluded || 0),
          allowSauna: this.form.allowSauna,
          allowGuests: this.form.allowGuests,
          popular: this.form.popular
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.modalOpen.set(false);
            this.toast.success(this.i18n.t('package.toastCreated'));
            this.loadPackages();
          },
          error: (err) => this.toast.error(this.i18n.t('package.toastCreateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    }
  }

  toggleStatus(p: PackageDto): void {
    const next: PackageStatus = p.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    this.gymApi.updatePackageStatus(p.id, next).subscribe({
      next: () => {
        this.toast.success(this.i18n.t('package.toastStatusChanged'), `${p.name} → ${next}`);
        this.loadPackages();
      },
      error: (err) => this.toast.error(this.i18n.t('notification.actionFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  askDelete(p: PackageDto): void {
    this.deletingPkg.set(p);
    this.deleteDialogOpen.set(true);
  }

  confirmDelete(): void {
    const target = this.deletingPkg();
    if (!target) return;
    this.submitting.set(true);
    this.gymApi
      .deletePackage(target.id)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.deleteDialogOpen.set(false);
          this.toast.success(this.i18n.t('package.toastDeleted'));
          this.loadPackages();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.deleteFailed'), err?.error?.message || this.i18n.t('notification.deleteFailed'))
      });
  }
}
