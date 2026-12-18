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
  templateUrl: './member-management.component.html',
  styleUrl: './member-management.component.scss'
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
    this.activeMemberQr.set(null);
    this.loadMemberQr(m.id, 'view');
  }

  closeQrModal(): void {
    if (this.qrLoading()) return;
    this.qrModalOpen.set(false);
    this.activeMemberQr.set(null);
  }

  regenerateMemberQr(): void {
    const current = this.activeMemberQr();
    if (!current || this.qrLoading()) return;
    this.loadMemberQr(current.memberId, 'regenerate');
  }

  private loadMemberQr(memberId: number, action: 'view' | 'regenerate'): void {
    const request = action === 'view'
      ? this.gymApi.getMemberQr(memberId)
      : this.gymApi.generateMemberQr(memberId);
    this.qrLoading.set(true);
    request
      .pipe(finalize(() => this.qrLoading.set(false)))
      .subscribe({
        next: (qr) => {
          this.activeMemberQr.set(qr);
          if (action === 'regenerate') {
            this.toast.success(this.i18n.t('member.toastQrGenerated'), `${qr.fullName} (${qr.memberCode})`);
          }
        },
        error: (err) => {
          if (action === 'view') this.qrModalOpen.set(false);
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

}
