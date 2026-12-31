import { Component, DestroyRef, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { collectPages, GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  BookingDto,
  GenderType,
  MemberDto,
  MemberQrDto,
  MembershipDto,
  MemberStatus,
  PackageDto,
  PageResponse
} from '../../../core/models/api.models';
import { finalize, forkJoin, of, Subscription } from 'rxjs';

const DEFAULT_MEMBER_FORM: {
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
  private readonly destroy = inject(DestroyRef);

  members = signal<MemberDto[]>([]);
  activePackages = signal<PackageDto[]>([]);
  readonly loadingPackages = signal(false);
  readonly packageLoadFailed = signal(false);
  private packageRequest?: Subscription;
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
  readonly detailMember = signal<MemberDto | null>(null);
  readonly details = signal<{ passes: PageResponse<MembershipDto>; bookings: PageResponse<BookingDto> } | null>(null);
  readonly detailError = signal<string | null>(null);
  private detailRequest?: Subscription;

  qrModalOpen = signal(false);
  qrLoading = signal(false);
  activeMemberQr = signal<MemberQrDto | null>(null);

  memberForm = { ...DEFAULT_MEMBER_FORM };

  assignPackageId: number | null = null;
  assignNotes = '';

  nextStatus: MemberStatus = 'ACTIVE';
  lockUserAccount = false;

  constructor() {
    watchGymChanges(() => {
      if (this.detailMember()) {
        if (this.detailRequest && !this.detailRequest.closed) return false;
        return this.loadDetails();
      }
      if (this.listRequest && !this.listRequest.closed) return false;
      if (this.submitting() || this.formModalOpen() || this.assignModalOpen() || this.statusModalOpen() || this.qrModalOpen()) return false;
      return this.loadMembers(true);
    });
  }

  ngOnInit(): void {
    this.loadMembers();
  }

  private listRequest?: Subscription;

  loadMembers(quiet = false): void {
    this.listRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.listRequest = this.gymApi
      .getMembers({
        keyword: this.keyword.trim() || undefined,
        status: this.statusFilter || undefined,
        gender: this.genderFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(takeUntilDestroyed(this.destroy), finalize(() => this.loading.set(false)))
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

  openDetails(member: MemberDto): void {
    if (!this.auth.isAdmin()) return;
    this.details.set(null);
    this.detailMember.set(member);
    this.loadDetails();
  }

  loadDetails(section?: 'passes' | 'bookings', page = 0): void {
    const memberId = this.detailMember()?.id;
    if (!memberId || !this.auth.isAdmin()) return;
    this.detailRequest?.unsubscribe();
    const current = this.details();
    this.detailError.set(null);
    this.detailRequest = forkJoin({
      passes: section === 'bookings' && current ? of(current.passes)
        : this.gymApi.getMemberships({ memberId, page: section === 'passes' ? page : current?.passes.page ?? 0, size: 4 }),
      bookings: section === 'passes' && current ? of(current.bookings)
        : this.gymApi.getBookings({ memberId, page: section === 'bookings' ? page : current?.bookings.page ?? 0, size: 5 })
    }).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: data => this.details.set(data),
      error: err => this.detailError.set(err?.error?.message || this.i18n.t('member.detailsError'))
    });
  }

  closeDetails(): void {
    this.detailRequest?.unsubscribe();
    this.detailMember.set(null);
    this.details.set(null);
    this.detailError.set(null);
  }

  openCreateModal(): void {
    this.editingMember.set(null);
    this.memberForm = { ...DEFAULT_MEMBER_FORM };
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
    if (m.eligible === false || m.hasActiveMembership) return;
    this.selectedMember.set(m);
    this.assignNotes = '';
    this.assignModalOpen.set(true);
    this.loadPackages();
  }

  loadPackages(): void {
    this.packageRequest?.unsubscribe();
    this.activePackages.set([]);
    this.assignPackageId = null;
    this.loadingPackages.set(true);
    this.packageLoadFailed.set(false);
    this.packageRequest = collectPages(page => this.gymApi.getPackages({ status: 'ACTIVE', page, size: 100 }))
      .pipe(takeUntilDestroyed(this.destroy), finalize(() => this.loadingPackages.set(false)))
      .subscribe({
        next: rows => this.activePackages.set(rows),
        error: () => {
          this.packageLoadFailed.set(true);
          this.toast.error(this.i18n.t('member.errorFallback'));
        }
      });
  }

  openStatusModal(m: MemberDto): void {
    this.selectedMember.set(m);
    this.nextStatus = m.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    this.lockUserAccount = false;
    this.statusModalOpen.set(true);
  }

  closeModals(): void {
    if (this.submitting()) return;
    this.packageRequest?.unsubscribe();
    this.formModalOpen.set(false);
    this.assignModalOpen.set(false);
    this.statusModalOpen.set(false);
  }

  saveMember(choosePackage = false): void {
    if (this.submitting()) return;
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
    const request = editing
      ? this.gymApi.updateMember(editing.id, this.memberDetails(null))
      : this.gymApi.createMember({
          ...this.memberDetails(undefined),
          email: this.memberForm.email.trim(),
          password: this.memberForm.password.trim()
        });

    request.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: member => {
        this.formModalOpen.set(false);
        this.toast.success(this.i18n.t(editing ? 'member.toastUpdated' : 'member.toastCreated'));
        this.loadMembers();
        if (!editing && choosePackage && member?.id) this.openAssignModal(member);
      },
      error: err => this.toast.error(
        this.i18n.t(editing ? 'member.toastUpdateError' : 'member.toastCreateError'),
        err?.error?.message || this.i18n.t('notification.checkDataRetry')
      )
    });
  }

  // Omit blank fields on creation and send null to clear them on update.
  private memberDetails<TEmpty>(empty: TEmpty) {
    const form = this.memberForm;
    return {
      fullName: form.fullName.trim(),
      phone: form.phone.trim() || empty,
      gender: form.gender || empty,
      dateOfBirth: form.dateOfBirth || empty,
      address: form.address.trim() || empty,
      heightCm: form.heightCm || empty,
      weightKg: form.weightKg || empty,
      notes: form.notes.trim() || empty
    };
  }

  submitAssignPackage(): void {
    const member = this.selectedMember();
    if (this.submitting() || member?.eligible === false || member?.hasActiveMembership) return;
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
          this.toast.success(this.i18n.t('membership.toastCreatedTitle'), this.i18n.t('membership.toastCreatedMsg'));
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
