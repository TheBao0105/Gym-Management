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
  template: `
    <div class="gp-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'checkin.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'checkin.subtitle' | t }}</p>
        </div>
      </div>

      <div class="gp-checkin-grid">
        <!-- Scanner / Input Card -->
        <div class="gp-card gp-card-pad">
          <div class="gp-scanner-head">
            <div>
              <h3 class="gp-card-title">{{ 'checkin.scannerCardTitle' | t }}</h3>
              <p class="gp-card-sub" style="margin-bottom:0;">
                {{ 'checkin.scannerCardSub' | t }}
              </p>
            </div>
            <div class="gp-scanner-actions">
              <input
                #qrImageInput
                type="file"
                accept="image/png,image/jpeg,image/webp,image/*"
                style="display:none;"
                (change)="onQrImageSelected($event)"
              />
              <button
                type="button"
                class="btn btn-secondary btn-sm"
                [disabled]="decodingImage() || scanning()"
                (click)="qrImageInput.click()"
              >
                {{ (decodingImage() ? 'checkin.scanningImageBtn' : 'checkin.scanFromImageBtn') | t }}
              </button>
              <button
                type="button"
                class="btn btn-sm"
                [ngClass]="cameraActive() ? 'btn-danger' : 'btn-primary'"
                [disabled]="startingCamera()"
                (click)="toggleCamera()"
              >
                {{ (startingCamera() ? 'checkin.openingCamera' : (cameraActive() ? 'checkin.stopCameraBtn' : 'checkin.startCameraBtn')) | t }}
              </button>
            </div>
          </div>

          <!-- Browser Unsupported Notice -->
          <div class="gp-alert gp-alert-warning" *ngIf="cameraUnsupportedMessage()" style="margin-top:12px;">
            <span>{{ cameraUnsupportedMessage() }}</span>
          </div>

          <!-- Camera Permission / Device Error -->
          <div class="gp-alert gp-alert-danger" *ngIf="cameraError()" style="margin-top:12px;">
            <span>{{ cameraError() }}</span>
          </div>

          <!-- Live Camera Viewport -->
          <div class="gp-camera-box" *ngIf="cameraActive()">
            <div class="gp-camera-toolbar">
              <select
                *ngIf="availableCameras().length > 1"
                class="gp-select gp-select-sm"
                [(ngModel)]="selectedDeviceId"
                name="selectedDeviceId"
                (change)="onCameraDeviceChange()"
              >
                <option value="">{{ 'checkin.autoCameraOpt' | t: { mode: (facingMode() === 'environment' ? 'checkin.rearCamera' : 'checkin.frontCamera') | t } }}</option>
                <option *ngFor="let cam of availableCameras()" [value]="cam.deviceId">
                  {{ cam.label }}
                </option>
              </select>

              <button
                type="button"
                class="btn btn-secondary btn-sm"
                (click)="switchFacingMode()"
              >
                {{ 'checkin.switchCameraBtn' | t: { mode: (facingMode() === 'environment' ? 'checkin.frontCamera' : 'checkin.rearCamera') | t } }}
              </button>
            </div>

            <div class="gp-video-wrap">
              <video
                #cameraVideo
                autoplay
                playsinline
                muted
                class="gp-camera-video"
              ></video>
              <div class="gp-scan-frame"></div>
            </div>
            <p class="gp-camera-hint">
              {{ 'checkin.cameraHint' | t }}
            </p>
          </div>

          <div class="gp-divider-label">{{ 'checkin.manualDivider' | t }}</div>

          <form (ngSubmit)="submitScan()" class="gp-scan-form">
            <div class="gp-field">
              <label class="gp-label">{{ 'checkin.codeInputLabel' | t }}</label>
              <input
                #manualScanInput
                type="text"
                class="gp-input mono"
                [(ngModel)]="scanCode"
                name="scanCode"
                [placeholder]="'checkin.codeInputPlaceholder' | t"
                autofocus
              />
            </div>

            <div class="gp-scan-row">
              <div class="gp-field" style="flex:1;">
                <label class="gp-label">{{ 'checkin.methodLabel' | t }}</label>
                <select class="gp-select" [(ngModel)]="scanMethod" name="scanMethod">
                  <option value="QR">{{ 'checkin.methodQrOpt' | t }}</option>
                  <option value="MANUAL">{{ 'checkin.methodManualOpt' | t }}</option>
                </select>
              </div>
              <button
                type="submit"
                class="btn btn-primary"
                style="margin-top:20px;"
                [disabled]="scanning() || !scanCode.trim()"
              >
                {{ (scanning() ? 'checkin.verifyingBtn' : 'checkin.verifyCheckinBtn') | t }}
              </button>
            </div>
          </form>

          <!-- Invalid / Forged QR Error Banner -->
          <div class="gp-result-banner result-denied" *ngIf="scanErrorBanner()">
            <div class="gp-result-header">
              <span class="gp-result-pill">{{ 'checkin.deniedInvalidPill' | t }}</span>
            </div>
            <h4>{{ 'checkin.cannotVerifyMember' | t }}</h4>
            <p>{{ 'checkin.reasonPrefix' | t }} <strong>{{ scanErrorBanner() }}</strong></p>
          </div>

          <!-- Result Banner -->
          <div
            class="gp-result-banner"
            *ngIf="lastResult() as res"
            [class.result-allowed]="res.allowed"
            [class.result-denied]="!res.allowed"
          >
            <div class="gp-result-header">
              <span class="gp-result-pill">
                {{ (res.allowed ? 'checkin.allowedPill' : 'checkin.deniedPill') | t }}
              </span>
              <span class="mono">{{ res.memberCode }} · {{ res.method }}</span>
            </div>
            <h4>{{ res.memberName }}</h4>
            <p *ngIf="res.allowed">
              {{ 'checkin.packagePrefix' | t }} <strong>{{ res.packageName || ('membership.statusActive' | t) }}</strong> ·
              {{ 'checkin.checkInTimePrefix' | t }} <span class="tabular-nums">{{ formatTime(res.checkInTime) }}</span>
            </p>
            <p *ngIf="!res.allowed">
              {{ 'checkin.packagePrefix' | t }} <strong>{{ res.packageName || ('checkin.noValidPackage' | t) }}</strong><br />
              {{ 'checkin.denialReasonPrefix' | t }} <strong>{{ res.denialReason || ('checkin.invalidCardFallback' | t) }}</strong>
            </p>
          </div>
        </div>

        <!-- History Table -->
        <div class="gp-card">
          <div class="gp-card-pad" style="border-bottom:1px solid var(--gp-border);display:flex;justify-content:space-between;align-items:center;gap:12px;flex-wrap:wrap;">
            <h3 class="gp-card-title" style="margin:0;">{{ 'checkin.historyTitle' | t }}</h3>
            <div style="display:flex;gap:8px;flex-wrap:wrap;">
              <input
                type="text"
                class="gp-input"
                style="width:200px;"
                [(ngModel)]="keyword"
                (keyup.enter)="search()"
                [placeholder]="'checkin.historySearchPlaceholder' | t"
              />
              <select class="gp-select" style="width:155px;" [(ngModel)]="statusFilter" (change)="search()">
                <option value="">{{ 'common.allStatuses' | t }}</option>
                <option value="CHECKED_IN">{{ 'checkin.statusInOpt' | t }}</option>
                <option value="CHECKED_OUT">{{ 'checkin.statusOutOpt' | t }}</option>
                <option value="DENIED">{{ 'checkin.statusDeniedOpt' | t }}</option>
              </select>
              <button type="button" class="btn btn-secondary btn-sm" (click)="search()">{{ 'common.filter' | t }}</button>
            </div>
          </div>

          <div class="gp-state-box" *ngIf="loading()">
            <div class="gp-spinner"></div>
            <h3>{{ 'checkin.loadingHistory' | t }}</h3>
          </div>

          <div class="gp-state-box" *ngIf="!loading() && error()">
            <h3>{{ 'checkin.errorHistoryTitle' | t }}</h3>
            <p>{{ error() }}</p>
            <button type="button" class="btn btn-primary" (click)="loadHistory()">{{ 'common.retry' | t }}</button>
          </div>

          <div class="gp-state-box" *ngIf="!loading() && !error() && history().length === 0">
            <h3>{{ 'checkin.emptyHistory' | t }}</h3>
          </div>

          <div class="gp-table-wrap" *ngIf="!loading() && !error() && history().length > 0">
            <table class="gp-table">
              <thead>
                <tr>
                  <th>{{ 'member.colMember' | t }}</th>
                  <th>{{ 'member.colPackage' | t }}</th>
                  <th>{{ 'checkin.colInOutTime' | t }}</th>
                  <th>{{ 'common.status' | t }}</th>
                  <th class="text-right">{{ 'common.actions' | t }}</th>
                </tr>
              </thead>
              <tbody>
                <tr *ngFor="let c of history()">
                  <td>
                    <div class="gp-cell-title">{{ c.memberName }}</div>
                    <div class="gp-cell-sub mono">{{ c.memberCode }} · {{ c.method }}</div>
                  </td>
                  <td>
                    <div>{{ c.packageName || '—' }}</div>
                    <div class="gp-cell-sub" *ngIf="c.denialReason">{{ c.denialReason }}</div>
                  </td>
                  <td class="tabular-nums">
                    <div>{{ 'checkin.inPrefix' | t }} {{ formatDateTime(c.checkInTime) }}</div>
                    <div class="gp-cell-sub" *ngIf="c.checkOutTime">{{ 'checkin.outPrefix' | t }} {{ formatTime(c.checkOutTime) }}</div>
                  </td>
                  <td>
                    <span class="gp-badge" [ngClass]="statusClass(c.status)">
                      {{ statusLabel(c.status) }}
                    </span>
                  </td>
                  <td class="text-right">
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      *ngIf="c.status === 'CHECKED_IN'"
                      (click)="doCheckOut(c)"
                    >
                      {{ 'checkin.checkoutBtn' | t }}
                    </button>
                    <span *ngIf="c.status !== 'CHECKED_IN'" class="gp-cell-sub">—</span>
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
      </div>
    </div>
  `,
  styles: [`
    .gp-checkin-grid {
      display: grid;
      grid-template-columns: 410px 1fr;
      gap: 20px;
      align-items: start;
    }
    .gp-scanner-head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
      flex-wrap: wrap;
    }
    .gp-scanner-actions {
      display: inline-flex;
      gap: 8px;
      align-items: center;
      flex-wrap: wrap;
    }
    .gp-camera-box {
      margin-top: 14px;
      padding: 12px;
      border-radius: 12px;
      background: #0f172a;
      color: #e2e8f0;
    }
    .gp-camera-toolbar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      margin-bottom: 10px;
      flex-wrap: wrap;
    }
    .gp-select-sm {
      height: 34px;
      font-size: 0.8rem;
      flex: 1;
      min-width: 150px;
    }
    .gp-video-wrap {
      position: relative;
      border-radius: 10px;
      overflow: hidden;
      background: #020617;
      aspect-ratio: 4 / 3;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .gp-camera-video {
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    .gp-scan-frame {
      position: absolute;
      width: 62%;
      height: 62%;
      border: 2px solid #38bdf8;
      border-radius: 14px;
      box-shadow: 0 0 0 9999px rgba(2, 6, 23, 0.32);
      pointer-events: none;
    }
    .gp-camera-hint {
      margin-top: 8px;
      font-size: 0.75rem;
      color: #cbd5e1;
      text-align: center;
    }
    .gp-divider-label {
      margin: 16px 0 12px;
      font-size: 0.75rem;
      font-weight: 600;
      text-transform: uppercase;
      letter-spacing: 0.04em;
      color: var(--gp-muted);
      border-top: 1px solid var(--gp-border);
      padding-top: 12px;
    }
    .gp-card-title { font-size: 1rem; font-weight: 700; color: var(--gp-heading); margin-bottom: 4px; }
    .gp-card-sub { font-size: 0.8125rem; color: var(--gp-muted); margin-bottom: 16px; }
    .gp-scan-form { display: flex; flex-direction: column; gap: 14px; }
    .gp-scan-row { display: flex; gap: 10px; align-items: flex-start; }
    .gp-result-banner {
      margin-top: 18px;
      padding: 16px;
      border-radius: 12px;
      border: 1px solid;
    }
    .result-allowed {
      background: var(--gp-success-bg);
      border-color: var(--gp-success-border);
      color: var(--gp-success-text);
    }
    .result-denied {
      background: var(--gp-danger-bg);
      border-color: var(--gp-danger-border);
      color: var(--gp-danger-text);
    }
    .gp-result-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 8px;
      font-size: 0.75rem;
      font-weight: 700;
    }
    .gp-result-banner h4 { font-size: 1.05rem; font-weight: 700; margin-bottom: 4px; }
    .gp-result-banner p { font-size: 0.85rem; }
    .gp-cell-title { font-weight: 600; color: var(--gp-heading); }
    .gp-cell-sub { font-size: 0.78rem; color: var(--gp-muted); margin-top: 2px; }
    .text-right { text-align: right; }
    @media (max-width: 1024px) {
      .gp-checkin-grid { grid-template-columns: 1fr; }
    }
  `]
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
