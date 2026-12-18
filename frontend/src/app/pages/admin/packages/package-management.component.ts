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
  templateUrl: './package-management.component.html',
  styleUrl: './package-management.component.scss'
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
