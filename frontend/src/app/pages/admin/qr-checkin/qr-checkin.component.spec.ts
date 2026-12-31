import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Subject, of } from 'rxjs';
import { vi } from 'vitest';
import { GymApiService } from '../../../core/services/api/gym-api.service';
import { QrCheckinComponent } from './qr-checkin.component';

describe('QR Check-in Camera Scanner (BarcodeDetector, permission denied, unsupported, cooldown, manual fallback)', () => {
  const originalBarcodeDetector = (globalThis as Record<string, unknown>)['BarcodeDetector'];
  const originalMediaDevices = navigator.mediaDevices;
  const preview = { memberId: 10, memberCode: 'APX-1001', memberName: 'Nguyễn Minh Tâm', avatarUrl: '/photos/an.jpg' };

  afterEach(() => {
    if (originalBarcodeDetector === undefined) {
      delete (globalThis as Record<string, unknown>)['BarcodeDetector'];
    } else {
      (globalThis as Record<string, unknown>)['BarcodeDetector'] = originalBarcodeDetector;
    }
    Object.defineProperty(navigator, 'mediaDevices', {
      value: originalMediaDevices,
      configurable: true,
      writable: true
    });
  });

  it('cannot confirm an ongoing PT booking as self-training', () => {
    const visit = { id: 8, bookingId: 26, openPtBooking: true, memberName: 'An', status: 'CHECKED_IN',
      checkInTime: '2026-12-29T07:00:00', pendingPtSessions: [] };
    const api = {
      getCheckInHistory: () => of({ content: [visit], totalElements: 1, totalPages: 1 }),
      checkOut: vi.fn(() => of({ ...visit, status: 'CHECKED_OUT' }))
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    const root = fixture.nativeElement;
    expect(root.querySelector('tbody .btn-primary')).toBeNull();
    expect(root.querySelector('tbody button').textContent).toContain(fixture.componentInstance.i18n.t('checkin.exitOnly'));
    root.querySelector('tbody button').click();
    fixture.detectChanges();
    root.querySelector('[role=dialog] .btn-primary').click();
    expect(api.checkOut).toHaveBeenCalledExactlyOnceWith(8, undefined, true);
  });

  it.each([true, false])('keeps PT checkout and staff settlement separate (reported before exit: %s)', reported => {
    const pt = { bookingId: 26, title: 'PT morning', startTime: '2026-12-29T08:00', endTime: '2026-12-29T09:00',
      report: reported ? 'COMPLETED' : null };
    const visit = { id: 8, bookingId: 26, memberCode: 'HV1', memberName: 'An', status: 'CHECKED_IN',
      checkInTime: '2026-12-29T07:00:00', workoutConfirmedAt: '', checkOutTime: '', pendingPtSessions: [pt] };
    const api = {
      getCheckInHistory: () => of({ content: [{ ...visit }], totalElements: 1, totalPages: 1 }),
      checkOut: vi.fn(() => {
        visit.status = 'CHECKED_OUT';
        visit.checkOutTime = '2026-12-29T09:10:00';
        return of({ ...visit });
      }),
      confirmPt: vi.fn(() => {
        visit.workoutConfirmedAt = '2026-12-29T09:11:00';
        visit.pendingPtSessions = [];
        return of({});
      })
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    const page = fixture.componentInstance;
    const row = () => fixture.nativeElement.querySelector('tbody tr');
    fixture.detectChanges();
    expect(row().querySelector('button').textContent).toContain(page.i18n.t('checkin.checkoutBtn'));
    page.confirmPt(page.history()[0], 26);
    expect(api.confirmPt).not.toHaveBeenCalled();
    row().querySelector('button').click();
    fixture.detectChanges();
    expect(api.checkOut).toHaveBeenCalledExactlyOnceWith(8);
    expect(api.confirmPt).not.toHaveBeenCalled();
    if (!reported) {
      expect(row().querySelector('button')).toBeNull();
      expect(row().textContent).toContain(page.i18n.t('checkin.waitTrainer'));
      pt.report = 'COMPLETED';
      window.dispatchEvent(new Event('gym-change'));
      fixture.detectChanges();
    }
    expect(row().textContent).toContain('PT morning');
    expect(row().querySelector('button').textContent).toContain(page.i18n.t('checkin.confirmPt'));
    row().querySelector('button').click();
    fixture.detectChanges();
    expect(api.confirmPt).toHaveBeenCalledExactlyOnceWith(26);
    expect(row().textContent).toContain(page.i18n.t('checkin.successful'));
    expect(row().querySelector('button')).toBeNull();
  });

  it('confirms only the chosen workout, then records success at checkout', () => {
    const visit = { id: 8, memberCode: 'HV1', memberName: 'An', status: 'CHECKED_IN',
      checkInTime: '2026-12-29T07:00:00', workoutConfirmedAt: '', checkOutTime: '' };
    const api = {
      getCheckInHistory: () => of({ content: [{ ...visit }], totalElements: 1, totalPages: 1 }),
      workoutSessions: vi.fn(() => of([{ id: 32, title: 'Yoga', startTime: '2026-12-29T08:00', endTime: '2026-12-29T09:00' }])),
      confirmWorkout: vi.fn(() => {
        visit.workoutConfirmedAt = '2026-12-29T09:05:00';
        return of({ ...visit });
      }),
      checkOut: vi.fn(() => {
        visit.status = 'CHECKED_OUT';
        visit.checkOutTime = '2026-12-29T09:10:00';
        return of({ ...visit });
      })
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    const root = fixture.nativeElement;
    root.querySelector('tbody button.btn-primary').click();
    fixture.detectChanges();
    root.querySelector('[role=dialog] input').click();
    fixture.detectChanges();
    root.querySelector('[role=dialog] .btn-primary').click();
    fixture.detectChanges();
    expect(api.confirmWorkout).toHaveBeenCalledWith(8, [32]);
    expect(api.checkOut).not.toHaveBeenCalled();
    expect(root.querySelector('tbody').textContent).toContain(fixture.componentInstance.i18n.t('checkin.waitCheckout'));
    root.querySelector('tbody button.btn-primary').click();
    fixture.detectChanges();
    expect(api.checkOut).toHaveBeenCalledWith(8);
    expect(root.querySelector('tbody').textContent).toContain(fixture.componentInstance.i18n.t('checkin.successful'));
    expect(root.querySelector('tbody button')).toBeNull();
  });

  it('requires an actual exit time for a previously confirmed, automatically closed visit', () => {
    const visit = { id: 8, memberCode: 'HV1', memberName: 'An', status: 'AUTO_CLOSED',
      checkInTime: '2026-12-29T07:00:00', workoutConfirmedAt: '2026-12-29T09:00:00' };
    const api = {
      getCheckInHistory: () => of({ content: [visit, { ...visit, id: 9, workoutConfirmedAt: null }] }),
      checkOut: vi.fn(() => of({ ...visit, status: 'CHECKED_OUT' }))
    };
    TestBed.configureTestingModule({ imports: [QrCheckinComponent], providers: [
      provideHttpClient(), provideRouter([]), { provide: GymApiService, useValue: api }
    ] });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    const root = fixture.nativeElement;
    expect(root.querySelectorAll('tbody button')).toHaveLength(1);
    expect(root.querySelector('tbody').textContent).toContain('Tự đóng do thiếu check-out');
    root.querySelector('tbody button').click();
    fixture.detectChanges();
    const submit = root.querySelector('[role=dialog] button.btn-primary');
    expect(submit.disabled).toBe(true);
    const time = root.querySelector('[role=dialog] input[type=time]');
    time.value = '09:15';
    time.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    submit.click();
    expect(api.checkOut).toHaveBeenCalledExactlyOnceWith(8, '09:15');
  });

  it('handles unsupported BarcodeDetector, camera permission denied, camera toggle off -> manual scan fallback, and 4s scan cooldown', async () => {
    const scannedPayloads: Array<{ code: string; method?: string }> = [];

    await TestBed.configureTestingModule({
      imports: [QrCheckinComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        {
          provide: GymApiService,
          useValue: {
            getCheckInHistory: () =>
              of({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }),
            previewManualCheckIn: () => of(preview),
            scanCheckIn: (body: { code: string; method?: string }) => {
              scannedPayloads.push(body);
              return of({
                id: 500 + scannedPayloads.length,
                memberId: 10,
                memberCode: 'APX-1001',
                memberName: 'Nguyễn Minh Tâm',
                membershipId: 50,
                packageName: 'VIP Gold',
                bookingId: null,
                checkInTime: new Date().toISOString(),
                checkOutTime: null,
                method: (body.method as 'QR' | 'MANUAL') || 'QR',
                status: 'CHECKED_IN',
                allowed: true,
                denialReason: null,
                createdAt: new Date().toISOString()
              });
            }
          }
        }
      ]
    }).compileComponents();

    const fixture = TestBed.createComponent(QrCheckinComponent);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    // 1. Trình duyệt không có BarcodeDetector native vẫn bật được Camera QR bình thường nhờ jsQR
    delete (globalThis as Record<string, unknown>)['BarcodeDetector'];
    Object.defineProperty(navigator, 'mediaDevices', {
      value: {
        getUserMedia: async () => ({ getTracks: () => [] })
      },
      configurable: true,
      writable: true
    });

    const canvas = vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
      drawImage: vi.fn(), getImageData: vi.fn()
    } as unknown as CanvasRenderingContext2D);
    try {
      await comp.startCamera();
      expect(canvas).toHaveBeenCalledWith('2d', { willReadFrequently: true });
    } finally { canvas.mockRestore(); }
    expect(comp.cameraActive()).toBe(true);
    expect(comp.cameraUnsupportedMessage()).toBeNull();
    comp.stopCamera(false);

    // 2. Camera bị từ chối quyền (NotAllowedError) -> hiển thị thông báo lỗi quyền camera
    class MockBarcodeDetector {
      async detect(): Promise<Array<{ rawValue?: string }>> {
        return [];
      }
    }
    (globalThis as Record<string, unknown>)['BarcodeDetector'] = MockBarcodeDetector;
    Object.defineProperty(navigator, 'mediaDevices', {
      value: {
        getUserMedia: async () => {
          const err = new Error('Permission denied');
          err.name = 'NotAllowedError';
          throw err;
        }
      },
      configurable: true,
      writable: true
    });

    await comp.startCamera();
    expect(comp.cameraActive()).toBe(false);
    expect(comp.cameraError()).toContain('Quyền truy cập Camera đã bị từ chối');

    // 3. Bật camera thành công -> sau đó tắt camera (track.stop()) và chuyển sang nhập mã thủ công
    let trackStopped = false;
    Object.defineProperty(navigator, 'mediaDevices', {
      value: {
        getUserMedia: async () => ({
          getTracks: () => [
            {
              stop: () => {
                trackStopped = true;
              }
            }
          ]
        }),
        enumerateDevices: async () => [
          { kind: 'videoinput', deviceId: 'cam-back', label: 'Back Camera' },
          { kind: 'videoinput', deviceId: 'cam-front', label: 'Front Camera' }
        ]
      },
      configurable: true,
      writable: true
    });

    await comp.startCamera();
    expect(comp.cameraActive()).toBe(true);
    expect(comp.availableCameras().length).toBe(2);

    // Kiểm tra cooldown 4 giây chống gửi liên tục cùng một mã QR
    const t0 = 1_700_000_000_000;
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0)).toBe(true);
    expect(comp.handleDetectedQrValue('', t0 + 500)).toBe(false);
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 1500)).toBe(false); // cooldown after removal
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 4500)).toBe(true);
    expect(comp.handleDetectedQrValue('GYM_QR:tok-abc', t0 + 9000)).toBe(false); // still held in view
    expect(scannedPayloads.length).toBe(2);

    // Tắt camera -> dừng MediaStreamTrack và dùng nhập mã thủ công dự phòng
    comp.stopCamera(true);
    expect(comp.cameraActive()).toBe(false);
    expect(trackStopped).toBe(true);

    comp.scanCode = 'APX-1001';
    comp.submitScan();
    expect(scannedPayloads.length).toBe(2);
    comp.identityChecked = true;
    comp.confirmManual();
    expect(scannedPayloads.length).toBe(3);
    expect(scannedPayloads[2]).toEqual({ code: 'APX-1001', method: 'MANUAL', verifiedMemberId: 10 });
    expect(comp.lastResult()?.allowed).toBe(true);
    comp.scanCode = 'gym_qr:tok-mixed';
    comp.submitScan();
    expect(scannedPayloads[3]).toEqual({ code: 'gym_qr:tok-mixed', method: 'QR' });

    comp.ngOnDestroy();
  });

  function scannerFixture(scanCheckIn = vi.fn()) {
    const previewManualCheckIn = (code: string) => of({ ...preview, memberCode: code });
    TestBed.configureTestingModule({
      imports: [QrCheckinComponent],
      providers: [
        provideRouter([]), provideHttpClient(),
        { provide: GymApiService, useValue: { scanCheckIn, previewManualCheckIn, getCheckInHistory: () => of({ content: [] }) } }
      ]
    });
    const fixture = TestBed.createComponent(QrCheckinComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('requires a fresh identity check after a failed photo or cancellation and blocks concurrent scans', () => {
    const scan = vi.fn();
    const fixture = scannerFixture(scan);
    const comp = fixture.componentInstance;
    const root = fixture.nativeElement;
    comp.scanCode = 'APX-1001';
    comp.submitScan();
    fixture.detectChanges();
    expect(root.querySelector('.manual-preview').textContent).toContain(preview.memberName);
    expect(root.querySelector('.manual-preview img').getAttribute('src')).toBe(preview.avatarUrl);
    expect(root.querySelector('.manual-preview button.btn-primary').disabled).toBe(true);
    comp.confirmManual();
    expect(comp.handleDetectedQrValue('GYM_QR:another')).toBe(false);
    root.querySelector('.identity-check input').click();
    root.querySelector('.manual-preview img').dispatchEvent(new Event('error'));
    fixture.detectChanges();
    expect(comp.identityChecked).toBe(false);
    expect(root.querySelector('.identity-check').textContent).toContain('giấy tờ có ảnh');
    root.querySelector('.manual-preview button.btn-secondary').click();
    fixture.detectChanges();
    expect(comp.manualPreview()).toBeNull();
    expect(comp.identityChecked).toBe(false);
    expect(scan).not.toHaveBeenCalled();
  });

  it('shows the member, expiry date and days remaining after a QR scan including the last valid day', () => {
    const result = { ...preview, id: 1, allowed: true, status: 'CHECKED_IN', packageName: 'Gym',
      checkInTime: '2026-12-29T07:00:00', membershipEndDate: '2026-12-31', daysRemaining: 2 };
    const scan = vi.fn().mockReturnValueOnce(of(result)).mockReturnValueOnce(of({
      ...result, membershipEndDate: '2026-12-29', daysRemaining: 0, avatarUrl: null
    }));
    const fixture = scannerFixture(scan);
    const comp = fixture.componentInstance;
    const root = fixture.nativeElement;
    comp.handleDetectedQrValue('GYM_QR:first');
    fixture.detectChanges();
    expect(root.querySelector('.result-allowed img').getAttribute('src')).toBe(preview.avatarUrl);
    expect(root.querySelector('.result-allowed').textContent).toContain(comp.i18n.formatDate('2026-12-31'));
    expect(root.querySelector('.remaining-days').textContent).toContain('Còn 2 ngày');
    comp.handleDetectedQrValue('GYM_QR:second');
    fixture.detectChanges();
    expect(root.querySelector('.missing-photo')).toBeTruthy();
    expect(root.querySelector('.remaining-days').textContent).toContain('Hết hạn hôm nay');
  });

  it('releases the camera and offers manual check-in when the browser cannot read frames', async () => {
    const stop = vi.fn();
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true, value: { getUserMedia: async () => ({ getTracks: () => [{ stop }] }) }
    });
    const canvas = vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);
    const scan = vi.fn(() => of({ id: 1, allowed: true, status: 'CHECKED_IN' }));
    const fixture = scannerFixture(scan);
    const comp = fixture.componentInstance;
    try {
      await comp.startCamera();
      expect(stop).toHaveBeenCalledTimes(1);
      expect(comp.cameraActive()).toBe(false);
      expect(comp.startingCamera()).toBe(false);
      expect(comp.cameraError()).toContain('nhập mã thủ công');
      expect(scan).not.toHaveBeenCalled();
      comp.scanCode = 'APX-1001';
      comp.submitScan();
      fixture.detectChanges();
      expect(scan).not.toHaveBeenCalled();
      fixture.nativeElement.querySelector('.identity-check input').click();
      fixture.detectChanges();
      fixture.nativeElement.querySelector('.manual-preview button.btn-primary').click();
      expect(scan).toHaveBeenCalledExactlyOnceWith({ code: 'APX-1001', method: 'MANUAL', verifiedMemberId: 10 });
    } finally {
      canvas.mockRestore();
      fixture.destroy();
    }
  });

  it('releases a late camera stream if staff already left the scanner', async () => {
    const stop = vi.fn();
    let allow!: () => void;
    const permission = new Promise<void>(resolve => { allow = resolve; });
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: { getUserMedia: async () => {
        await permission;
        return { getTracks: () => [{ stop }] };
      } }
    });
    const fixture = scannerFixture();
    const comp = fixture.componentInstance;
    const opening = comp.startCamera();
    fixture.destroy();
    allow();
    await opening;
    try {
      expect(stop).toHaveBeenCalledTimes(1);
      expect(comp.cameraActive()).toBe(false);
      expect(comp.startingCamera()).toBe(false);
    } finally {
      comp.stopCamera();
    }
  });

  it('serializes manual, camera and uploaded QR scans even when the network is slow', () => {
    const result = new Subject<unknown>();
    const scan = vi.fn(() => result);
    const comp = scannerFixture(scan).componentInstance;
    comp.scanCode = 'APX-123';
    comp.scanMethod = 'MANUAL';
    comp.decodingImage.set(true);
    comp.submitScan();
    expect(comp.handleDetectedQrValue('GYM_QR:one')).toBe(false);
    expect(scan).not.toHaveBeenCalled();
    comp.decodingImage.set(false);
    expect(comp.handleDetectedQrValue('GYM_QR:one')).toBe(true);
    comp.submitScan();
    expect(scan).toHaveBeenCalledTimes(1);
    expect(comp.scanning()).toBe(true);
    result.complete();
    comp.submitScan();
    expect(scan).toHaveBeenCalledTimes(1);
    comp.identityChecked = true;
    comp.confirmManual();
    expect(scan).toHaveBeenCalledTimes(2);
  });
});
