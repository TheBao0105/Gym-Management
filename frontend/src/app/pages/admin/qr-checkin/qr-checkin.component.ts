import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  OnInit,
  PLATFORM_ID,
  ViewChild,
  computed,
  inject,
  signal
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  CheckInDto,
  CheckInMember,
  WorkoutSession,
  CheckInMethod,
  CheckInStatus
} from '../../../core/models/api.models';
import { finalize, Subscription } from 'rxjs';
import jsQR from 'jsqr';

export interface CameraDeviceOption {
  deviceId: string;
  label: string;
}

@Component({
  selector: 'app-qr-checkin',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginationComponent, TranslatePipe],
  templateUrl: './qr-checkin.component.html',
  styleUrl: './qr-checkin.component.scss'
})
export class QrCheckinComponent implements OnInit, OnDestroy {
  static readonly SCAN_COOLDOWN_MS = 4000;

  private readonly destroyRef = inject(DestroyRef);
  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);

  @ViewChild('cameraVideo') private cameraVideoRef?: ElementRef<HTMLVideoElement>;
  @ViewChild('manualScanInput') private manualInputRef?: ElementRef<HTMLInputElement>;

  scanCode = '';
  scanMethod: CheckInMethod = 'MANUAL';
  scanning = signal(false);
  decodingImage = signal(false);
  readonly manualPreview = signal<CheckInMember | null>(null);
  readonly scanBusy = computed(() => this.scanning() || this.decodingImage() || !!this.manualPreview());
  readonly failedPhoto = signal<string | null>(null);
  identityChecked = false;
  lastResult = signal<CheckInDto | null>(null);
  scanErrorBanner = signal<string | null>(null);

  cameraActive = signal(false);
  startingCamera = signal(false);
  private readonly cameraErrorKey = signal<string | null>(null);
  private readonly cameraUnsupportedKey = signal<string | null>(null);
  readonly cameraError = computed(() => {
    const key = this.cameraErrorKey();
    return key ? this.i18n.t(key) : null;
  });
  readonly cameraUnsupportedMessage = computed(() => {
    const key = this.cameraUnsupportedKey();
    return key ? this.i18n.t(key) : null;
  });
  facingMode = signal<'environment' | 'user'>('environment');
  availableCameras = signal<CameraDeviceOption[]>([]);
  selectedDeviceId = '';

  protected mediaStream: MediaStream | null = null;
  private cameraRun = 0;
  private scanCanvas: HTMLCanvasElement | null = null;
  private scanCanvasCtx: CanvasRenderingContext2D | null = null;
  private detectTimer: ReturnType<typeof setInterval> | null = null;
  private detectingFrame = false;
  private visibleQr = '';
  private lastDetectedValue = '';
  private lastDetectedAtMs = 0;

  history = signal<CheckInDto[]>([]);
  loading = signal(true);
  error = signal<string | null>(null);

  page = signal(0);
  readonly size = 10;
  totalElements = signal(0);
  totalPages = signal(0);

  keyword = '';
  statusFilter: CheckInStatus | '' = '';
  private listRequest?: Subscription;

  constructor() {
    watchGymChanges(() => {
      if ((this.listRequest && !this.listRequest.closed) || this.scanBusy() || this.visitBusy()) return false;
      return this.loadHistory(true);
    });
  }

  ngOnInit(): void {
    this.loadHistory();
  }

  ngOnDestroy(): void {
    this.listRequest?.unsubscribe();
    this.stopCamera();
  }

  isMediaDevicesSupported(): boolean {
    if (!isPlatformBrowser(this.platformId)) return false;
    return typeof navigator !== 'undefined' && !!navigator.mediaDevices?.getUserMedia;
  }

  async toggleCamera(): Promise<void> {
    if (this.cameraActive()) {
      this.stopCamera(true);
      return;
    }
    await this.startCamera();
  }

  async startCamera(): Promise<void> {
    this.cameraErrorKey.set(null);
    this.cameraUnsupportedKey.set(null);

    if (!this.isMediaDevicesSupported()) {
      this.cameraUnsupportedKey.set('checkin.unsupportedMedia');
      return;
    }

    this.stopCamera();
    const run = this.cameraRun;
    this.startingCamera.set(true);
    try {
      const videoConstraints: MediaTrackConstraints = this.selectedDeviceId
        ? { deviceId: { exact: this.selectedDeviceId } }
        : { facingMode: { ideal: this.facingMode() } };

      const stream = await navigator.mediaDevices.getUserMedia({
        video: videoConstraints,
        audio: false
      });

      // Permission can resolve after navigation, stop, or a camera switch.
      if (run !== this.cameraRun) {
        stream.getTracks().forEach(track => track.stop());
        return;
      }
      this.mediaStream = stream;
      this.ensureScanCanvas();
      if (!this.scanCanvasCtx) {
        this.stopCamera(true);
        this.cameraErrorKey.set('checkin.errCameraGeneric');
        return;
      }
      this.cameraActive.set(true);

      this.startDetectionLoop();
      await this.refreshCameraDevices(run);
    } catch (err: unknown) {
      if (run !== this.cameraRun) return;
      this.stopCamera();
      this.cameraErrorKey.set(this.resolveCameraErrorKey(err));
    } finally {
      if (run === this.cameraRun) this.startingCamera.set(false);
    }
  }

  stopCamera(focusManualInput = false): void {
    this.cameraRun++;
    this.startingCamera.set(false);
    if (this.detectTimer) {
      clearInterval(this.detectTimer);
      this.detectTimer = null;
    }
    this.detectingFrame = false;
    this.visibleQr = '';
    this.stopStreamTracks();
    if (this.cameraVideoRef?.nativeElement) {
      this.cameraVideoRef.nativeElement.srcObject = null;
    }
    this.cameraActive.set(false);

    if (focusManualInput && this.manualInputRef?.nativeElement) {
      this.manualInputRef.nativeElement.focus();
    }
  }

  async switchFacingMode(): Promise<void> {
    this.selectedDeviceId = '';
    this.facingMode.set(this.facingMode() === 'environment' ? 'user' : 'environment');
    if (this.cameraActive()) {
      await this.startCamera();
    }
  }

  async onCameraDeviceChange(): Promise<void> {
    if (this.cameraActive()) {
      await this.startCamera();
    }
  }

  shouldProcessScannedCode(rawValue: string, nowMs: number = Date.now()): boolean {
    const trimmed = rawValue.trim();
    if (!trimmed || this.scanBusy()) {
      return false;
    }
    if (
      trimmed === this.lastDetectedValue &&
      nowMs - this.lastDetectedAtMs < QrCheckinComponent.SCAN_COOLDOWN_MS
    ) {
      return false;
    }
    this.lastDetectedValue = trimmed;
    this.lastDetectedAtMs = nowMs;
    return true;
  }

  handleDetectedQrValue(rawValue: string, nowMs: number = Date.now()): boolean {
    const code = rawValue.trim();
    if (!code) {
      this.visibleQr = '';
      return false;
    }
    // A card held in view is still one presentation, even after the cooldown.
    if (code === this.visibleQr || !this.shouldProcessScannedCode(code, nowMs)) return false;
    this.visibleQr = code;
    this.executeScan(code);
    return true;
  }

  submitScan(): void {
    const code = this.scanCode.trim();
    if (!code || this.scanBusy()) return;
    if (this.scanMethod === 'QR' || /^GYM_QR:/i.test(code)) {
      this.executeScan(code);
      return;
    }
    this.scanning.set(true);
    this.lastResult.set(null);
    this.scanErrorBanner.set(null);
    this.failedPhoto.set(null);
    this.gymApi.previewManualCheckIn(code)
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.scanning.set(false)))
      .subscribe({
        next: member => this.manualPreview.set(member),
        error: err => this.showScanError(err?.error?.message || this.i18n.t('checkin.errInvalidScanCode'))
      });
  }

  cancelManual(): void {
    this.manualPreview.set(null);
    this.identityChecked = false;
    this.scanCode = '';
  }

  confirmManual(): void {
    const member = this.manualPreview();
    if (!member || !this.identityChecked || this.scanning()) return;
    this.cancelManual();
    this.executeScan(member.memberCode, member.memberId);
  }

  onQrImageSelected(event: Event): void {
    if (!isPlatformBrowser(this.platformId)) return;
    const input = event.target as HTMLInputElement | null;
    const file = input?.files?.[0];
    if (input) {
      input.value = '';
    }
    if (!file || this.scanBusy()) return;

    this.decodingImage.set(true);
    this.lastResult.set(null);
    this.scanErrorBanner.set(null);

    const objectUrl = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(objectUrl);
      if (this.destroyRef.destroyed) return;
      let decoded: string | null = null;
      try {
        decoded = this.decodeQrFromImageElement(img);
      } catch {
        // Decoding may fail even for a file the browser could open.
      }
      this.decodingImage.set(false);
      if (decoded) {
        this.executeScan(decoded);
      } else {
        this.showScanError(this.i18n.t('checkin.errNoQrInImage'));
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      if (this.destroyRef.destroyed) return;
      this.decodingImage.set(false);
      this.showScanError(this.i18n.t('checkin.errNoQrInImage'));
    };
    img.src = objectUrl;
  }

  private showScanError(msg: string): void {
    this.lastResult.set(null);
    this.scanErrorBanner.set(msg);
    this.toast.error(this.i18n.t('checkin.toastScanError'), msg);
  }

  private decodeQrFromImageElement(img: HTMLImageElement): string | null {
    const srcW = img.naturalWidth || img.width;
    const srcH = img.naturalHeight || img.height;
    if (srcW <= 0 || srcH <= 0) return null;

    const canvas = document.createElement('canvas');
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return null;

    for (const maxDim of [900, 480]) {
      const scale = Math.min(1, maxDim / Math.max(srcW, srcH));
      const drawW = Math.max(1, Math.round(srcW * scale));
      const drawH = Math.max(1, Math.round(srcH * scale));
      const pad = 20;
      const canvasW = drawW + pad * 2;
      const canvasH = drawH + pad * 2;

      canvas.width = canvasW;
      canvas.height = canvasH;
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, canvasW, canvasH);
      ctx.drawImage(img, pad, pad, drawW, drawH);

      const imageData = ctx.getImageData(0, 0, canvasW, canvasH);
      const qrResult = jsQR(imageData.data, canvasW, canvasH, {
        inversionAttempts: 'attemptBoth'
      });
      if (qrResult?.data?.trim()) {
        return qrResult.data.trim();
      }
    }
    return null;
  }

  private executeScan(code: string, verifiedMemberId?: number): void {
    if (this.scanning() || this.destroyRef.destroyed) return;
    this.scanning.set(true);
    this.lastResult.set(null);
    this.failedPhoto.set(null);
    this.scanErrorBanner.set(null);

    this.gymApi
      .scanCheckIn(verifiedMemberId === undefined ? { code, method: 'QR' } : { code, method: 'MANUAL', verifiedMemberId })
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.scanning.set(false)))
      .subscribe({
        next: (res) => {
          this.lastResult.set(res);
          this.scanErrorBanner.set(null);
          this.scanCode = '';
          if (res.allowed) {
            this.toast.success(this.i18n.t('checkin.toastValidTitle'), `${res.memberName} (${res.memberCode})`);
          } else {
            this.toast.error(this.i18n.t('checkin.toastDeniedTitle'), res.denialReason || this.i18n.t('checkin.invalidCardFallback'));
          }
          this.loadHistory();
        },
        error: err => this.showScanError(err?.error?.message || this.i18n.t('checkin.errInvalidScanCode'))
      });
  }

  private async refreshCameraDevices(run: number): Promise<void> {
    if (!navigator.mediaDevices?.enumerateDevices) return;
    try {
      const devices = await navigator.mediaDevices.enumerateDevices();
      if (run !== this.cameraRun) return;
      const videoInputs = devices
        .filter((d) => d.kind === 'videoinput')
        .map((d, idx) => ({
          deviceId: d.deviceId,
          label: d.label || this.i18n.t('checkin.cameraDeviceFallback', { index: idx + 1 })
        }));
      this.availableCameras.set(videoInputs);
    } catch {
      if (run === this.cameraRun) this.availableCameras.set([]);
    }
  }

  private ensureScanCanvas(): void {
    if (!isPlatformBrowser(this.platformId) || typeof document === 'undefined') {
      return;
    }
    if (!this.scanCanvasCtx) {
      this.scanCanvas = document.createElement('canvas');
      this.scanCanvasCtx = this.scanCanvas.getContext('2d', { willReadFrequently: true });
    }
  }

  private startDetectionLoop(): void {
    if (this.detectTimer) {
      clearInterval(this.detectTimer);
    }
    this.detectTimer = setInterval(() => {
      if (!this.cameraActive() || this.detectingFrame || this.scanBusy()) {
        return;
      }
      const videoEl = this.cameraVideoRef?.nativeElement;
      if (!videoEl || videoEl.readyState < 2 || !videoEl.videoWidth || !videoEl.videoHeight) {
        return;
      }
      if (!this.scanCanvas || !this.scanCanvasCtx) {
        return;
      }

      this.detectingFrame = true;
      try {
        const srcW = videoEl.videoWidth;
        const srcH = videoEl.videoHeight;
        const maxDim = 640;
        const scale = Math.min(1, maxDim / Math.max(srcW, srcH));
        const targetW = Math.max(1, Math.round(srcW * scale));
        const targetH = Math.max(1, Math.round(srcH * scale));

        if (this.scanCanvas.width !== targetW || this.scanCanvas.height !== targetH) {
          this.scanCanvas.width = targetW;
          this.scanCanvas.height = targetH;
        }

        this.scanCanvasCtx.drawImage(videoEl, 0, 0, targetW, targetH);
        const imageData = this.scanCanvasCtx.getImageData(0, 0, targetW, targetH);
        const qrResult = jsQR(imageData.data, targetW, targetH, {
          inversionAttempts: 'attemptBoth'
        });

        this.handleDetectedQrValue(qrResult?.data ?? '');
      } catch {
        // Bỏ qua frame lỗi tạm thời, không ngắt camera
      } finally {
        this.detectingFrame = false;
      }
    }, 220);
  }

  private stopStreamTracks(): void {
    if (this.mediaStream) {
      for (const track of this.mediaStream.getTracks()) {
        track.stop();
      }
      this.mediaStream = null;
    }
  }

  private resolveCameraErrorKey(err: unknown): string {
    const name = (err as { name?: string })?.name || '';
    if (name === 'NotAllowedError' || name === 'PermissionDeniedError') {
      return 'checkin.errPermissionDenied';
    }
    if (name === 'NotFoundError' || name === 'DevicesNotFoundError') {
      return 'checkin.errDeviceNotFound';
    }
    if (name === 'NotReadableError' || name === 'TrackStartError') {
      return 'checkin.errDeviceBusy';
    }
    return 'checkin.errCameraGeneric';
  }

  loadHistory(quiet = false): void {
    this.listRequest?.unsubscribe();
    if (!quiet) this.loading.set(true);
    this.error.set(null);
    this.listRequest = this.gymApi
      .getCheckInHistory({
        keyword: this.keyword.trim() || undefined,
        status: this.statusFilter || undefined,
        page: this.page(),
        size: this.size
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.history.set(res.content || []);
          const latest = this.lastResult();
          const current = latest && res.content?.find(row => row.id === latest.id);
          if (current) this.lastResult.set(current.status === 'AUTO_CLOSED' ? null : current);
          this.totalElements.set(res.totalElements || 0);
          this.totalPages.set(res.totalPages || 0);
        },
        error: (err) => this.error.set(err?.error?.message || this.i18n.t('checkin.errorHistoryFallback'))
      });
  }

  search(): void {
    this.page.set(0);
    this.loadHistory();
  }

  onPageChange(p: number): void {
    this.page.set(p);
    this.loadHistory();
  }

  readonly visit = signal<CheckInDto | null>(null);
  readonly sessions = signal<WorkoutSession[]>([]);
  readonly visitBusy = signal(false);
  readonly selectedIds = new Set<number>();
  exitOnly = false;
  missedExitTime = '';

  openVisit(c: CheckInDto, exitOnly = false): void {
    if (this.visitBusy()) return;
    this.exitOnly = exitOnly;
    this.missedExitTime = '';
    this.selectedIds.clear();
    this.sessions.set([]);
    this.visit.set(c);
    if (exitOnly || c.status === 'AUTO_CLOSED') return;
    this.visitBusy.set(true);
    this.gymApi.workoutSessions(c.id).pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.visitBusy.set(false))).subscribe({
      next: rows => this.sessions.set(rows),
      error: err => {
        this.visit.set(null);
        this.toast.error(err.error?.message || this.i18n.t('notification.actionFailed'));
      }
    });
  }

  confirmVisit(c: CheckInDto): void {
    if (this.visitBusy()) return;
    this.visitBusy.set(true);
    this.gymApi.confirmWorkout(c.id, [...this.selectedIds]).pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.visitBusy.set(false))).subscribe({
      next: updated => {
        this.visit.set(null);
        this.toast.success(this.i18n.t('checkin.waitCheckout'));
        this.refreshVisit(updated);
      },
      error: err => this.toast.error(err.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  private refreshVisit(updated: CheckInDto): void {
    if (this.lastResult()?.id === updated.id) this.lastResult.set(updated);
    this.loadHistory();
  }

  confirmPt(c: CheckInDto, bookingId: number): void {
    if (this.visitBusy() || c.status !== 'CHECKED_OUT' ||
        !c.pendingPtSessions?.some(s => s.bookingId === bookingId && s.report === 'COMPLETED')) return;
    this.visitBusy.set(true);
    this.gymApi.confirmPt(bookingId).pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.visitBusy.set(false))).subscribe({
      next: () => {
        this.toast.success(this.i18n.t('checkin.ptConfirmed'));
        this.loadHistory();
      },
      error: err => this.toast.error(err.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  doCheckOut(c: CheckInDto): void {
    if (this.visitBusy() || (c.status === 'AUTO_CLOSED' && !this.missedExitTime)) return;
    this.visitBusy.set(true);
    const checkout = c.status === 'AUTO_CLOSED'
      ? this.gymApi.checkOut(c.id, this.missedExitTime)
      : this.visit() && this.exitOnly
        ? this.gymApi.checkOut(c.id, undefined, true)
        : this.gymApi.checkOut(c.id);
    checkout.pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.visitBusy.set(false))).subscribe({
      next: updated => {
        this.visit.set(null);
        if (updated.pendingPtSessions?.length) {
          if (this.statusFilter === 'CHECKED_IN') this.statusFilter = '';
          this.toast.success(this.i18n.t('checkin.toastCheckedOutTitle'), this.statusLabel(updated));
        } else {
          this.toast.success(this.i18n.t('checkin.toastCheckedOutTitle'),
            this.i18n.t(updated.workoutConfirmedAt ? 'checkin.toastCheckedOutMsg' : 'checkin.exitOnly', { name: c.memberName }));
        }
        this.refreshVisit(updated);
      },
      error: (err) => this.toast.error(this.i18n.t('checkin.toastCheckoutError'), err?.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  statusLabel(visit: CheckInDto): string {
    const s = visit.status;
    if (s === 'AUTO_CLOSED') return this.i18n.t('workoutHistory.status.AUTO_CLOSED');
    if (visit.pendingPtSessions?.length) {
      if (!visit.pendingPtSessions.some(pt => pt.report === 'COMPLETED')) return this.i18n.t('checkin.waitTrainer');
      return this.i18n.t(s === 'CHECKED_OUT' ? 'ptPortal.awaitingStaff' : 'ptPortal.awaitingCheckout');
    }
    if (visit.workoutConfirmedAt) return this.i18n.t(s === 'CHECKED_OUT' ? 'checkin.successful' : 'checkin.waitCheckout');
    if (s === 'CHECKED_IN') return this.i18n.t('checkin.statusCheckedIn');
    if (s === 'CHECKED_OUT') return this.i18n.t('checkin.statusCheckedOut');
    return this.i18n.t('checkin.statusDenied');
  }

  statusClass(s: CheckInStatus): string {
    if (s === 'AUTO_CLOSED') return 'gp-badge-warning';
    if (s === 'CHECKED_IN') return 'gp-badge-success';
    if (s === 'CHECKED_OUT') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }
}
