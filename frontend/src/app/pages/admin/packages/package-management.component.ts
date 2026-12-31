import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  PACKAGE_CATALOG,
  PackageCategory,
  PackageDto,
  PackageStatus
} from '../../../core/models/api.models';
import { finalize, Subscription } from 'rxjs';

const DEFAULT_PACKAGE_FORM: {
  code: string;
  name: string;
  description: string;
  category: PackageCategory;
  price: number;
  originalPrice: number | null;
  durationDays: number;
  ptSessionsIncluded: number;
  popular: boolean;
} = {
  code: '',
  name: '',
  description: '',
  category: 'SELF',
  price: 1200000,
  originalPrice: null,
  durationDays: 30,
  ptSessionsIncluded: 0,
  popular: false
};

@Component({
  selector: 'app-package-management',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, PaginationComponent, ConfirmDialogComponent, TranslatePipe],
  templateUrl: './package-management.component.html',
  styleUrl: './package-management.component.scss'
})
export class PackageManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);

  readonly categories = PACKAGE_CATALOG;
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

  form = { ...DEFAULT_PACKAGE_FORM };
  benefitsText = '';

  constructor() {
    watchGymChanges(() => {
      if (this.listRequest && !this.listRequest.closed) return false;
      if (this.submitting() || this.modalOpen() || this.deleteDialogOpen()) return false;
      return this.loadPackages(true);
    });
  }

  ngOnInit(): void {
    this.loadPackages();
  }

  private listRequest?: Subscription;

  loadPackages(quiet = false): void {
    this.listRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.listRequest = this.gymApi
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
    this.form = { ...DEFAULT_PACKAGE_FORM };
    this.benefitsText = '';
    this.modalOpen.set(true);
  }

  openEditModal(p: PackageDto): void {
    this.editingPkg.set(p);
    this.form = {
      code: p.code,
      name: p.name,
      description: p.description || '',
      category: p.category || 'SELF',
      price: p.price,
      originalPrice: p.originalPrice,
      durationDays: p.durationDays,
      ptSessionsIncluded: p.ptSessionsIncluded || 0,
      popular: p.popular
    };
    this.benefitsText = (p.benefits || []).join('\n');
    this.modalOpen.set(true);
  }

  closeModal(): void {
    if (!this.submitting()) this.modalOpen.set(false);
  }

  get includesPt(): boolean {
    return this.form.category === 'PREMIUM' || this.form.category === 'PT_ONLY';
  }

  changeTier(): void {
    if (!this.includesPt) this.form.ptSessionsIncluded = 0;
  }

  savePackage(): void {
    if (this.includesPt && (!Number.isInteger(this.form.ptSessionsIncluded) || this.form.ptSessionsIncluded < 1)) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('schedule.ptMinimum'));
      return;
    }
    const editing = this.editingPkg();
    const form = this.form;
    if (!form.name.trim() || (!editing && !form.code.trim())) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.packageCodeAndNameRequired'));
      return;
    }

    const details = {
      name: form.name.trim(),
      benefits: this.benefitsText.split('\n').map(line => line.trim()).filter(Boolean),
      price: Number(form.price),
      durationDays: Number(form.durationDays),
      category: form.category,
      ptSessionsIncluded: Number(form.ptSessionsIncluded || 0),
      popular: form.popular
    };
    const description = form.description.trim() || undefined;
    const originalPrice = form.originalPrice ? Number(form.originalPrice) : undefined;

    this.submitting.set(true);
    const request = editing
      ? this.gymApi.updatePackage(editing.id, {
          ...details,
          description: description ?? null,
          originalPrice: originalPrice ?? null,
          // Keep the existing month value for edits unrelated to duration.
          durationMonths: editing.durationDays === form.durationDays ? editing.durationMonths : undefined
        })
      : this.gymApi.createPackage({ ...details, code: form.code.trim(), description, originalPrice });

    request.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: () => {
        this.modalOpen.set(false);
        this.toast.success(this.i18n.t(editing ? 'package.toastUpdated' : 'package.toastCreated'));
        this.loadPackages();
      },
      error: err => this.toast.error(
        this.i18n.t(editing ? 'member.toastUpdateError' : 'package.toastCreateError'),
        err?.error?.message || this.i18n.t('notification.checkDataRetry')
      )
    });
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
