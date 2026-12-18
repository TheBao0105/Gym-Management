import {
  Component,
  ElementRef,
  OnDestroy,
  OnInit,
  PLATFORM_ID,
  ViewChild,
  computed,
  inject,
  signal
} from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymApiService } from '../../../core/services/gym-api.service';
import { I18nService } from '../../../core/services/i18n.service';
import { ToastService } from '../../../core/services/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';
import {
  CheckInDto,
  CheckInMethod,
  CheckInStatus
} from '../../../core/models/api.models';
import { finalize } from 'rxjs';
import jsQR from 'jsqr';

export interface DetectedBarcodeItem {
  rawValue?: string;
}

export interface NativeBarcodeDetector {
  detect(source: ImageBitmapSource): Promise<DetectedBarcodeItem[]>;
}

export type BarcodeDetectorConstructor = new (options?: { formats?: string[] }) => NativeBarcodeDetector;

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

  private readonly gymApi = inject(GymApiService);
  readonly i18n = inject(I18nService);
  private readonly toast = inject(ToastService);
  private readonly platformId = inject(PLATFORM_ID);

  @ViewChild('cameraVideo') private cameraVideoRef?: ElementRef<HTMLVideoElement>;
  @ViewChild('manualScanInput') private manualInputRef?: ElementRef<HTMLInputElement>;

  scanCode = '';
  scanMethod: CheckInMethod = 'QR';
  scanning = signal(false);
  decodingImage = signal(false);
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

  private mediaStream: MediaStream | null = null;
  private scanCanvas: HTMLCanvasElement | null = null;
  private scanCanvasCtx: CanvasRenderingContext2D | null = null;
  private detectTimer: ReturnType<typeof setInterval> | null = null;
  private detectingFrame = false;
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

  ngOnInit(): void {
    this.loadHistory();
  }

  ngOnDestroy(): void {
    this.stopCamera();
  }

  isBarcodeDetectorSupported(): boolean {
    if (!isPlatformBrowser(this.platformId)) return false;
    return typeof (globalThis as { BarcodeDetector?: unknown }).BarcodeDetector === 'function';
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

    this.startingCamera.set(true);
    try {
      const videoConstraints: MediaTrackConstraints = this.selectedDeviceId
        ? { deviceId: { exact: this.selectedDeviceId } }
        : { facingMode: { ideal: this.facingMode() } };

      const stream = await navigator.mediaDevices.getUserMedia({
        video: videoConstraints,
        audio: false
      });

      this.stopStreamTracks();
      this.mediaStream = stream;
      this.ensureScanCanvas();
      this.cameraActive.set(true);

      await this.refreshCameraDevices();
      this.attachStreamToVideo();
      this.startDetectionLoop();
    } catch (err: unknown) {
      this.stopCamera(false);
      this.cameraErrorKey.set(this.resolveCameraErrorKey(err));
    } finally {
      this.startingCamera.set(false);
    }
  }

  stopCamera(focusManualInput = false): void {
    if (this.detectTimer) {
      clearInterval(this.detectTimer);
      this.detectTimer = null;
    }
    this.detectingFrame = false;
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
    if (!trimmed || this.scanning()) {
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
    if (!this.shouldProcessScannedCode(rawValue, nowMs)) {
      return false;
    }
    this.executeScan(rawValue.trim(), 'QR');
    return true;
  }

  submitScan(): void {
    const code = this.scanCode.trim();
    if (!code) return;
    const effectiveMethod: CheckInMethod = code.startsWith('GYM_QR:') ? 'QR' : this.scanMethod;
    this.executeScan(code, effectiveMethod);
  }

  onQrImageSelected(event: Event): void {
    if (!isPlatformBrowser(this.platformId)) return;
    const input = event.target as HTMLInputElement | null;
    const file = input?.files?.[0];
    if (input) {
      input.value = '';
    }
    if (!file) return;

    this.decodingImage.set(true);
    this.scanErrorBanner.set(null);

    const objectUrl = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(objectUrl);
      try {
        const decoded = this.decodeQrFromImageElement(img);
        if (decoded) {
          this.executeScan(decoded, 'QR');
        } else {
          const msg = this.i18n.t('checkin.errNoQrInImage');
          this.lastResult.set(null);
          this.scanErrorBanner.set(msg);
          this.toast.error(this.i18n.t('checkin.toastScanError'), msg);
        }
      } finally {
        this.decodingImage.set(false);
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      this.decodingImage.set(false);
      const msg = this.i18n.t('checkin.errNoQrInImage');
      this.lastResult.set(null);
      this.scanErrorBanner.set(msg);
      this.toast.error(this.i18n.t('checkin.toastScanError'), msg);
    };
    img.src = objectUrl;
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

  private executeScan(code: string, method: CheckInMethod): void {
    this.scanning.set(true);
    this.scanErrorBanner.set(null);

    this.gymApi
      .scanCheckIn({ code, method })
      .pipe(finalize(() => this.scanning.set(false)))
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
        error: (err) => {
          const msg = err?.error?.message || this.i18n.t('checkin.errInvalidScanCode');
          this.lastResult.set(null);
          this.scanErrorBanner.set(msg);
          this.toast.error(this.i18n.t('checkin.toastScanError'), msg);
        }
      });
  }

  private async refreshCameraDevices(): Promise<void> {
    if (!navigator.mediaDevices?.enumerateDevices) return;
    try {
      const devices = await navigator.mediaDevices.enumerateDevices();
      const videoInputs = devices
        .filter((d) => d.kind === 'videoinput')
        .map((d, idx) => ({
          deviceId: d.deviceId,
          label: d.label || this.i18n.t('checkin.cameraDeviceFallback', { index: idx + 1 })
        }));
      this.availableCameras.set(videoInputs);
    } catch {
      this.availableCameras.set([]);
    }
  }

  private attachStreamToVideo(): void {
    setTimeout(() => {
      const videoEl = this.cameraVideoRef?.nativeElement;
      if (videoEl && this.mediaStream) {
        videoEl.srcObject = this.mediaStream;
        videoEl.play?.().catch(() => {});
      }
    }, 0);
  }

  private ensureScanCanvas(): void {
    if (!isPlatformBrowser(this.platformId) || typeof document === 'undefined') {
      return;
    }
    if (!this.scanCanvas) {
      this.scanCanvas = document.createElement('canvas');
      this.scanCanvasCtx = this.scanCanvas.getContext('2d', { willReadFrequently: true });
    }
  }

  private startDetectionLoop(): void {
    if (this.detectTimer) {
      clearInterval(this.detectTimer);
    }
    this.detectTimer = setInterval(() => {
      if (!this.cameraActive() || this.detectingFrame || this.scanning()) {
        return;
      }
      const videoEl = this.cameraVideoRef?.nativeElement;
      if (!videoEl || videoEl.readyState < 2 || !videoEl.videoWidth || !videoEl.videoHeight) {
        return;
      }
      this.ensureScanCanvas();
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

        if (qrResult?.data?.trim()) {
          this.handleDetectedQrValue(qrResult.data);
        }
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

  loadHistory(): void {
    this.loading.set(true);
    this.error.set(null);
    this.gymApi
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

  doCheckOut(c: CheckInDto): void {
    this.gymApi.checkOut(c.id).subscribe({
      next: () => {
        this.toast.success(
          this.i18n.t('checkin.toastCheckedOutTitle'),
          this.i18n.t('checkin.toastCheckedOutMsg', { name: c.memberName })
        );
        this.loadHistory();
      },
      error: (err) => this.toast.error(this.i18n.t('checkin.toastCheckoutError'), err?.error?.message || this.i18n.t('notification.actionFailed'))
    });
  }

  statusLabel(s: CheckInStatus): string {
    if (s === 'CHECKED_IN') return this.i18n.t('checkin.statusCheckedIn');
    if (s === 'CHECKED_OUT') return this.i18n.t('checkin.statusCheckedOut');
    return this.i18n.t('checkin.statusDenied');
  }

  statusClass(s: CheckInStatus): string {
    if (s === 'CHECKED_IN') return 'gp-badge-success';
    if (s === 'CHECKED_OUT') return 'gp-badge-neutral';
    return 'gp-badge-danger';
  }

  formatDateTime(iso: string): string {
    return this.i18n.formatDateTime(iso);
  }

  formatTime(iso: string): string {
    return this.i18n.formatTime(iso);
  }
}
