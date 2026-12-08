import { Component, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  GenderType,
  MemberDto,
  MemberQrDto,
  MemberStatus,
  PackageDto
} from '../../../core/models/api.models';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-member-management',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, TranslatePipe],
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'member.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'member.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn btn-primary" (click)="openCreateModal()">
          {{ 'member.addBtn' | t }}
        </button>
      </div>

      <!-- Filter Bar -->
      <div class="gp-card gp-card-pad" style="margin-bottom: 18px;">
        <div class="gp-toolbar">
          <div class="gp-search-box">
            <input
              type="text"
              class="gp-input"
              [(ngModel)]="keyword"
              (keyup.enter)="search()"
              [placeholder]="'member.searchPlaceholder' | t"
            />
          </div>
          <select class="gp-select" style="width: 170px;" [(ngModel)]="statusFilter" (change)="search()">
            <option value="">{{ 'common.allStatuses' | t }}</option>
            <option value="ACTIVE">{{ 'member.statusActiveOpt' | t }}</option>
            <option value="INACTIVE">{{ 'member.statusInactiveOpt' | t }}</option>
            <option value="SUSPENDED">{{ 'member.statusSuspendedOpt' | t }}</option>
          </select>
          <select class="gp-select" style="width: 140px;" [(ngModel)]="genderFilter" (change)="search()">
            <option value="">{{ 'common.allGenders' | t }}</option>
            <option value="MALE">{{ 'common.gender.MALE' | t }}</option>
            <option value="FEMALE">{{ 'common.gender.FEMALE' | t }}</option>
            <option value="OTHER">{{ 'common.gender.OTHER' | t }}</option>
          </select>
          <button type="button" class="btn btn-secondary" (click)="search()">{{ 'common.search' | t }}</button>
        </div>
      </div>

      <!-- Loading -->
      <div class="gp-card gp-state-box" *ngIf="loading()">
        <div class="gp-spinner"></div>
        <h3>{{ 'member.loading' | t }}</h3>
      </div>

      <!-- Error -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && error()">
        <h3>{{ 'member.errorTitle' | t }}</h3>
        <p>{{ error() }}</p>
        <button type="button" class="btn btn-primary" (click)="loadMembers()">{{ 'common.retry' | t }}</button>
      </div>

      <!-- Empty -->
      <div class="gp-card gp-state-box" *ngIf="!loading() && !error() && members().length === 0">
        <h3>{{ 'member.emptyTitle' | t }}</h3>
        <p>{{ 'member.emptyDesc' | t }}</p>
      </div>

      <!-- Table -->
      <div class="gp-card" *ngIf="!loading() && !error() && members().length > 0">
        <div class="gp-table-wrap">
          <table class="gp-table">
            <thead>
              <tr>
                <th>{{ 'member.colCode' | t }}</th>
                <th>{{ 'member.colMember' | t }}</th>
                <th>{{ 'member.colContact' | t }}</th>
                <th>{{ 'member.colJoinDate' | t }}</th>
                <th>{{ 'member.colPackage' | t }}</th>
                <th>{{ 'common.status' | t }}</th>
                <th class="text-right">{{ 'common.actions' | t }}</th>
              </tr>
            </thead>
            <tbody>
              <tr *ngFor="let m of members()">
                <td class="mono">{{ m.memberCode }}</td>
                <td>
                  <div class="gp-cell-title">{{ m.fullName }}</div>
                  <div class="gp-cell-sub">{{ genderLabel(m.gender) }}</div>
                </td>
                <td>
                  <div>{{ m.email }}</div>
                  <div class="gp-cell-sub tabular-nums">{{ m.phone || ('common.noPhone' | t) }}</div>
                </td>
                <td class="tabular-nums">{{ m.joinDate }}</td>
                <td>
                  <span class="gp-badge" [ngClass]="m.hasActiveMembership ? 'gp-badge-success' : 'gp-badge-neutral'">
                    {{ (m.hasActiveMembership ? 'member.hasPackage' : 'member.noPackage') | t }}
                  </span>
                </td>
                <td>
                  <span class="gp-badge" [ngClass]="memberStatusBadge(m.status)">
                    {{ memberStatusLabel(m.status) }}
                  </span>
                </td>
                <td class="text-right">
                  <div class="gp-row-actions">
                    <button type="button" class="btn btn-primary btn-sm" (click)="openQrModal(m)">
                      {{ 'member.qrBtn' | t }}
                    </button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="openEditModal(m)">
                      {{ 'common.edit' | t }}
                    </button>
                    <button type="button" class="btn btn-secondary btn-sm" (click)="openAssignModal(m)">
                      {{ 'member.assignPkgBtn' | t }}
                    </button>
                    <button
                      type="button"
                      class="btn btn-sm"
                      *ngIf="auth.isAdmin()"
                      [ngClass]="m.status === 'ACTIVE' ? 'btn-danger' : 'btn-primary'"
                      (click)="openStatusModal(m)"
                    >
                      {{ (m.status === 'ACTIVE' ? 'member.lockOrStatusBtn' : 'member.activateBtn') | t }}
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

      <!-- Create / Edit Member Modal -->
      <div class="gp-modal-backdrop" *ngIf="formModalOpen()" (click)="closeModals()">
        <div class="gp-modal gp-modal-lg" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ (editingMember() ? 'member.editModalTitle' : 'member.createModalTitle') | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <form (ngSubmit)="saveMember()">
            <div class="gp-modal-body">
              <div class="gp-modal-form-grid">
              <div class="gp-field">
                <label class="gp-label">{{ 'member.fullNameLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="memberForm.fullName" name="fullName" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'member.emailLabel' | t }}</label>
                <input
                  type="email"
                  class="gp-input"
                  [(ngModel)]="memberForm.email"
                  name="email"
                  [disabled]="!!editingMember()"
                  required
                />
              </div>

              <div class="gp-field" *ngIf="!editingMember()">
                <label class="gp-label">{{ 'member.initPasswordLabel' | t }}</label>
                <input type="password" class="gp-input" [(ngModel)]="memberForm.password" name="password" [placeholder]="'auth.passwordMinPlaceholder' | t" minlength="6" required />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'member.phoneLabel' | t }}</label>
                <input type="tel" class="gp-input" [(ngModel)]="memberForm.phone" name="phone" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'member.genderLabel' | t }}</label>
                <select class="gp-select" [(ngModel)]="memberForm.gender" name="gender">
                  <option value="">{{ 'common.selectOption' | t }}</option>
                  <option value="MALE">{{ 'common.gender.MALE' | t }}</option>
                  <option value="FEMALE">{{ 'common.gender.FEMALE' | t }}</option>
                  <option value="OTHER">{{ 'common.gender.OTHER' | t }}</option>
                </select>
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'member.dobLabel' | t }}</label>
                <input type="date" class="gp-input" [(ngModel)]="memberForm.dateOfBirth" name="dateOfBirth" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'member.heightLabel' | t }}</label>
                <input type="number" class="gp-input" [(ngModel)]="memberForm.heightCm" name="heightCm" />
              </div>

              <div class="gp-field">
                <label class="gp-label">{{ 'member.weightLabel' | t }}</label>
                <input type="number" step="0.1" class="gp-input" [(ngModel)]="memberForm.weightKg" name="weightKg" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'member.addressLabel' | t }}</label>
                <input type="text" class="gp-input" [(ngModel)]="memberForm.address" name="address" />
              </div>

              <div class="gp-field gp-col-span-2">
                <label class="gp-label">{{ 'common.notes' | t }}</label>
                <textarea class="gp-textarea" rows="2" [(ngModel)]="memberForm.notes" name="notes"></textarea>
              </div>
              </div>
            </div>
            <div class="gp-modal-footer">
              <button type="button" class="btn btn-secondary" (click)="closeModals()" [disabled]="submitting()">{{ 'common.cancel' | t }}</button>
              <button type="submit" class="btn btn-primary" [disabled]="submitting()">
                {{ (submitting() ? 'common.saving' : (editingMember() ? 'common.saveUpdate' : 'member.createSubmit')) | t }}
              </button>
            </div>
          </form>
        </div>
      </div>

      <!-- Assign Package Modal -->
      <div class="gp-modal-backdrop" *ngIf="assignModalOpen()" (click)="closeModals()">
        <div class="gp-modal" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'member.assignModalTitle' | t: { name: selectedMember()?.fullName } }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <div class="gp-field">
              <label class="gp-label">{{ 'member.selectPackageLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="assignPackageId" name="assignPackageId">
                <option [ngValue]="null">{{ 'member.selectPackageOpt' | t }}</option>
                <option *ngFor="let p of activePackages()" [ngValue]="p.id">
                  {{ p.name }} — {{ p.price | number:'1.0-0' }} {{ 'common.currencySymbol' | t }} ({{ p.durationDays }} {{ 'common.days' | t }})
                </option>
              </select>
            </div>
            <div class="gp-field">
              <label class="gp-label">{{ 'common.notes' | t }}</label>
              <textarea class="gp-textarea" rows="2" [(ngModel)]="assignNotes" name="assignNotes"></textarea>
            </div>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.close' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="submitAssignPackage()" [disabled]="submitting()">
              {{ (submitting() ? 'common.creating' : 'member.createMembershipBtn') | t }}
            </button>
          </div>
        </div>
      </div>

      <!-- Admin Status Modal -->
      <div class="gp-modal-backdrop" *ngIf="statusModalOpen()" (click)="closeModals()">
        <div class="gp-modal" style="max-width:440px;" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'member.statusModalTitle' | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeModals()">✕</button>
          </div>
          <div class="gp-modal-body" style="display:flex;flex-direction:column;gap:14px;">
            <p style="font-size:0.875rem;color:var(--gp-muted);">
              {{ 'member.memberPrefix' | t }} <strong>{{ selectedMember()?.fullName }}</strong> ({{ selectedMember()?.memberCode }})
            </p>
            <div class="gp-field">
              <label class="gp-label">{{ 'member.newStatusLabel' | t }}</label>
              <select class="gp-select" [(ngModel)]="nextStatus" name="nextStatus">
                <option value="ACTIVE">{{ 'member.statusOptActive' | t }}</option>
                <option value="INACTIVE">{{ 'member.statusOptInactive' | t }}</option>
                <option value="SUSPENDED">{{ 'member.statusOptSuspended' | t }}</option>
              </select>
            </div>
            <label class="gp-checkbox-row" *ngIf="nextStatus !== 'ACTIVE'">
              <input type="checkbox" [(ngModel)]="lockUserAccount" name="lockUserAccount" />
              <span>{{ 'member.lockLinkedAccount' | t }}</span>
            </label>
          </div>
          <div class="gp-modal-footer">
            <button type="button" class="btn btn-secondary" (click)="closeModals()">{{ 'common.cancel' | t }}</button>
            <button type="button" class="btn btn-primary" (click)="submitStatusChange()" [disabled]="submitting()">
              {{ 'member.updateBtn' | t }}
            </button>
          </div>
        </div>
      </div>

      <!-- Member QR Modal -->
      <div class="gp-modal-backdrop" *ngIf="qrModalOpen()" (click)="closeQrModal()">
        <div class="gp-modal" style="max-width:440px;" (click)="$event.stopPropagation()">
          <div class="gp-modal-header">
            <h3>{{ 'member.qrModalTitle' | t }}</h3>
            <button type="button" class="gp-modal-close" (click)="closeQrModal()">✕</button>
          </div>
          <div class="gp-modal-body gp-qr-modal-body">
            <div *ngIf="qrLoading() && !activeMemberQr()" class="gp-state-box" style="padding:24px 0;">
              <div class="gp-spinner"></div>
              <p style="margin-top:10px;">{{ 'member.qrLoading' | t }}</p>
            </div>

            <ng-container *ngIf="activeMemberQr() as qr">
              <div class="gp-qr-member-meta">
                <div class="gp-qr-member-name">{{ qr.fullName }}</div>
                <div class="gp-qr-member-code mono">{{ qr.memberCode }}</div>
              </div>

              <div class="gp-qr-frame">
                <img
                  [src]="resolveQrImageSrc(qr.qrImageBase64)"
                  [alt]="qr.memberCode + ' QR'"
                  class="gp-qr-img"
                />
              </div>

              <div class="gp-qr-payload mono">{{ qr.qrPayload }}</div>
            </ng-container>
          </div>
          <div class="gp-modal-footer" style="justify-content:center;gap:10px;">
            <button
              type="button"
              class="btn btn-primary"
              [disabled]="qrLoading() || !activeMemberQr()"
              (click)="downloadQrPng()"
            >
              {{ 'member.downloadQrPngBtn' | t }}
            </button>
            <button
              type="button"
              class="btn btn-secondary"
              [disabled]="qrLoading() || !activeMemberQr()"
              (click)="regenerateMemberQr()"
            >
              {{ (qrRegenerating() ? 'member.regeneratingQrBtn' : 'member.regenerateQrBtn') | t }}
            </button>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .gp-row-actions { display: inline-flex; gap: 6px; justify-content: flex-end; flex-wrap: wrap; }
    .text-right { text-align: right; }
    .gp-modal-lg { max-width: 680px; }
    .gp-modal-form-grid {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 14px;
    }
    .gp-col-span-2 { grid-column: span 2; }
    .gp-checkbox-row {
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: 0.875rem;
      color: var(--gp-text);
      cursor: pointer;
    }
    .gp-qr-modal-body {
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
      gap: 12px;
    }
    .gp-qr-member-name {
      font-size: 1.05rem;
      font-weight: 700;
      color: var(--gp-heading);
    }
    .gp-qr-member-code {
      font-size: 0.85rem;
      color: var(--gp-muted);
      margin-top: 2px;
    }
    .gp-qr-frame {
      padding: 12px;
      background: #ffffff;
      border: 1px solid var(--gp-border);
      border-radius: 14px;
      display: inline-flex;
      align-items: center;
      justify-content: center;
    }
    .gp-qr-img {
      width: 240px;
      height: 240px;
      object-fit: contain;
      display: block;
    }
    .gp-qr-payload {
      font-size: 0.78rem;
      color: var(--gp-muted);
      background: var(--gp-surface-2, rgba(148, 163, 184, 0.12));
      padding: 6px 10px;
      border-radius: 8px;
      word-break: break-all;
      max-width: 100%;
    }
    @media (max-width: 640px) {
      .gp-modal-form-grid { grid-template-columns: 1fr; }
      .gp-col-span-2 { grid-column: span 1; }
    }
  `]
})
export class MemberManagementComponent implements OnInit {
  private readonly gymApi = inject(GymApiService);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);

  members = signal<MemberDto[]>([]);
  activePackages = signal<PackageDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);
  submitting = signal(false);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  statusFilter: MemberStatus | '' = '';
  genderFilter: GenderType | '' = '';

  formModalOpen = signal(false);
  editingMember = signal<MemberDto | null>(null);
  assignModalOpen = signal(false);
  statusModalOpen = signal(false);
  selectedMember = signal<MemberDto | null>(null);

  qrModalOpen = signal(false);
  qrLoading = signal(false);
  qrRegenerating = signal(false);
  activeMemberQr = signal<MemberQrDto | null>(null);

  memberForm: {
    fullName: string;
    email: string;
    password: string;
    phone: string;
    gender: GenderType | '';
    dateOfBirth: string;
    address: string;
    heightCm: number | null;
    weightKg: number | null;
    notes: string;
  } = {
    fullName: '',
    email: '',
    password: '',
    phone: '',
    gender: '',
    dateOfBirth: '',
    address: '',
    heightCm: null,
    weightKg: null,
    notes: ''
  };

  assignPackageId: number | null = null;
  assignNotes = '';

  nextStatus: MemberStatus = 'ACTIVE';
  lockUserAccount = false;

  ngOnInit(): void {
    this.loadMembers();
    this.gymApi.getPackages({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({
      next: (res) => this.activePackages.set(res.content || [])
    });
  }

  loadMembers(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
      .getMembers({
        keyword: this.keyword.trim() || undefined,
        status: this.statusFilter || undefined,
        gender: this.genderFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.members.set(res.content || []);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('member.errorFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadMembers();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadMembers();
  }

  openCreateModal(): void {
    this.editingMember.set(null);
    this.memberForm = {
      fullName: '',
      email: '',
      password: '',
      phone: '',
      gender: '',
      dateOfBirth: '',
      address: '',
      heightCm: null,
      weightKg: null,
      notes: ''
    };
    this.formModalOpen.set(true);
  }

  openEditModal(m: MemberDto): void {
    this.editingMember.set(m);
    this.memberForm = {
      fullName: m.fullName,
      email: m.email,
      password: '',
      phone: m.phone || '',
      gender: m.gender || '',
      dateOfBirth: m.dateOfBirth || '',
      address: m.address || '',
      heightCm: m.heightCm,
      weightKg: m.weightKg,
      notes: m.notes || ''
    };
    this.formModalOpen.set(true);
  }

  openAssignModal(m: MemberDto): void {
    this.selectedMember.set(m);
    this.assignPackageId = null;
    this.assignNotes = '';
    this.assignModalOpen.set(true);
  }

  openStatusModal(m: MemberDto): void {
    this.selectedMember.set(m);
    this.nextStatus = m.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    this.lockUserAccount = false;
    this.statusModalOpen.set(true);
  }

  closeModals(): void {
    if (this.submitting()) return;
    this.formModalOpen.set(false);
    this.assignModalOpen.set(false);
    this.statusModalOpen.set(false);
  }

  saveMember(): void {
    if (!this.memberForm.fullName.trim() || !this.memberForm.email.trim()) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.nameAndEmailRequired'));
      return;
    }

    const editing = this.editingMember();
    if (!editing && (!this.memberForm.password || this.memberForm.password.trim().length < 6)) {
      this.toast.warning(this.i18n.t('validation.invalidPasswordTitle'), this.i18n.t('validation.initPasswordMin6'));
      return;
    }

    this.submitting.set(true);
    if (editing) {
      this.gymApi
        .updateMember(editing.id, {
          fullName: this.memberForm.fullName.trim(),
          phone: this.memberForm.phone.trim() || null,
          gender: (this.memberForm.gender || null) as GenderType | null,
          dateOfBirth: this.memberForm.dateOfBirth || null,
          address: this.memberForm.address.trim() || null,
          heightCm: this.memberForm.heightCm || null,
          weightKg: this.memberForm.weightKg || null,
          notes: this.memberForm.notes.trim() || null
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: () => {
            this.formModalOpen.set(false);
            this.toast.success(this.i18n.t('member.toastUpdated'));
            this.loadMembers();
          },
          error: (err) => this.toast.error(this.i18n.t('member.toastUpdateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    } else {
      this.gymApi
        .createMember({
          fullName: this.memberForm.fullName.trim(),
          email: this.memberForm.email.trim(),
          password: this.memberForm.password.trim() || undefined,
          phone: this.memberForm.phone.trim() || undefined,
          gender: (this.memberForm.gender || undefined) as GenderType | undefined,
          dateOfBirth: this.memberForm.dateOfBirth || undefined,
          address: this.memberForm.address.trim() || undefined,
          heightCm: this.memberForm.heightCm || undefined,
          weightKg: this.memberForm.weightKg || undefined,
          notes: this.memberForm.notes.trim() || undefined
        })
        .pipe(finalize(() => this.submitting.set(false)))
        .subscribe({
          next: (created) => {
            this.formModalOpen.set(false);
            this.toast.success(this.i18n.t('member.toastCreated'));
            this.loadMembers();
            if (created?.id) {
              this.openQrModal(created);
            }
          },
          error: (err) => this.toast.error(this.i18n.t('member.toastCreateError'), err?.error?.message || this.i18n.t('notification.checkDataRetry'))
        });
    }
  }

  submitAssignPackage(): void {
    const member = this.selectedMember();
    if (!member || !this.assignPackageId) {
      this.toast.warning(this.i18n.t('validation.missingInfoTitle'), this.i18n.t('validation.selectPackageRequired'));
      return;
    }

    this.submitting.set(true);
    this.gymApi
      .createMembership({
        memberId: member.id,
        packageId: this.assignPackageId,
        notes: this.assignNotes.trim() || undefined
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.assignModalOpen.set(false);
          this.toast.success(this.i18n.t('member.toastAssignedTitle'), this.i18n.t('member.toastAssignedMsg'));
          this.loadMembers();
        },
        error: (err) => this.toast.error(this.i18n.t('member.toastAssignError'), err?.error?.message || this.i18n.t('notification.actionFailed'))
      });
  }

  submitStatusChange(): void {
    const member = this.selectedMember();
    if (!member) return;
    this.submitting.set(true);
    this.gymApi
      .updateMemberStatus(
        member.id,
        this.nextStatus,
        this.nextStatus !== 'ACTIVE' ? this.lockUserAccount : false
      )
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.statusModalOpen.set(false);
          this.toast.success(this.i18n.t('member.toastStatusUpdated'));
          this.loadMembers();
        },
        error: (err) => this.toast.error(this.i18n.t('notification.updateFailed'), err?.error?.message || this.i18n.t('notification.actionFailed'))
      });
  }

  genderLabel(g: GenderType | null): string {
    if (g === 'MALE') return this.i18n.t('common.gender.MALE');
    if (g === 'FEMALE') return this.i18n.t('common.gender.FEMALE');
    if (g === 'OTHER') return this.i18n.t('common.gender.OTHER');
    return this.i18n.t('common.gender.UNKNOWN');
  }

  memberStatusLabel(s: MemberStatus): string {
    return this.i18n.t(`member.statusBadge.${s}`);
  }

  memberStatusBadge(s: MemberStatus): string {
    if (s === 'ACTIVE') return 'gp-badge-success';
    if (s === 'INACTIVE') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }

  openQrModal(m: MemberDto): void {
    this.qrModalOpen.set(true);
    this.qrLoading.set(true);
    this.qrRegenerating.set(false);
    this.activeMemberQr.set(null);

    const req$ = m.checkinToken
      ? this.gymApi.getMemberQr(m.id)
      : this.gymApi.generateMemberQr(m.id);

    req$
      .pipe(finalize(() => this.qrLoading.set(false)))
      .subscribe({
        next: (qr) => {
          this.activeMemberQr.set(qr);
          this.syncMemberQrInList(qr);
        },
        error: (err) => {
          this.qrModalOpen.set(false);
          this.toast.error(
            this.i18n.t('member.toastQrError'),
            err?.error?.message || this.i18n.t('notification.actionFailed')
          );
        }
      });
  }

  closeQrModal(): void {
    if (this.qrLoading()) return;
    this.qrModalOpen.set(false);
    this.activeMemberQr.set(null);
  }

  regenerateMemberQr(): void {
    const current = this.activeMemberQr();
    if (!current || this.qrLoading()) return;

    this.qrLoading.set(true);
    this.qrRegenerating.set(true);
    this.gymApi
      .generateMemberQr(current.memberId)
      .pipe(
        finalize(() => {
          this.qrLoading.set(false);
          this.qrRegenerating.set(false);
        })
      )
      .subscribe({
        next: (qr) => {
          this.activeMemberQr.set(qr);
          this.syncMemberQrInList(qr);
          this.toast.success(this.i18n.t('member.toastQrGenerated'), `${qr.fullName} (${qr.memberCode})`);
        },
        error: (err) => {
          this.toast.error(
            this.i18n.t('member.toastQrError'),
            err?.error?.message || this.i18n.t('notification.actionFailed')
          );
        }
      });
  }

  resolveQrImageSrc(base64OrDataUri: string): string {
    if (!base64OrDataUri) return '';
    return base64OrDataUri.startsWith('data:image')
      ? base64OrDataUri
      : `data:image/png;base64,${base64OrDataUri}`;
  }

  downloadQrPng(): void {
    const qr = this.activeMemberQr();
    if (!qr || !isPlatformBrowser(this.platformId)) return;

    const dataUrl = this.resolveQrImageSrc(qr.qrImageBase64);
    const link = document.createElement('a');
    link.href = dataUrl;
    const safeCode = (qr.memberCode || `member-${qr.memberId}`).replace(/[^a-zA-Z0-9_-]/g, '_');
    link.download = `GymPro-QR-${safeCode}.png`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  }

  private syncMemberQrInList(qr: MemberQrDto): void {
    this.members.update((list) =>
      list.map((item) =>
        item.id === qr.memberId
          ? { ...item, checkinToken: qr.checkinToken, qrPayload: qr.qrPayload }
          : item
      )
    );
  }
}
