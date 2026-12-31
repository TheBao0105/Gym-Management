import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MemberWorkoutHistoryComponent } from './member-workout-history.component';

describe('MemberWorkoutHistoryComponent', () => {
  let fixture: ComponentFixture<MemberWorkoutHistoryComponent>;
  let http: HttpTestingController;
  let view: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [MemberWorkoutHistoryComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberWorkoutHistoryComponent);
    view = fixture.nativeElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  function expectVisits(page: number) {
    const request = http.expectOne(req => req.method === 'GET' && req.url.endsWith('/checkin/history'));
    expect(request.request.params.get('successfulOnly')).toBe('true');
    expect(request.request.params.get('page')).toBe(String(page));
    expect(request.request.params.get('size')).toBe('10');
    expect(request.request.params.has('memberId')).toBe(false);
    return request;
  }

  it('renders gym visits and retries the requested page after a loading error', () => {
    expect(view.querySelector('[role="status"]')).toBeTruthy();

    expectVisits(0).flush({
      data: {
        content: [
          { id: 15, status: 'CHECKED_IN', checkInTime: '2026-12-10T08:05:00', checkOutTime: null, packageName: 'VIP' },
          { id: 14, status: 'CHECKED_OUT', checkInTime: '2026-12-09T08:10:00', checkOutTime: '2026-12-09T09:20:00', packageName: 'VIP' }
        ],
        page: 0, size: 10, totalElements: 11, totalPages: 2
      }
    });
    fixture.detectChanges();
    const rows = view.querySelectorAll('tbody tr');
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('10/12/2026 08:05');
    expect(rows[0].textContent).toContain('Đã vào phòng tập');
    expect(rows[0].closest('table')?.classList.contains('gp-table-cards')).toBe(true);
    expect(Array.from(rows[0].querySelectorAll('td'), cell => cell.dataset['label']))
      .toEqual(['Giờ vào', 'Giờ ra', 'Gói tập', 'Trạng thái']);
    expect(rows[1].textContent).toContain('09/12/2026 09:20');
    expect(rows[1].textContent).toContain('Đã ra về');

    view.querySelector<HTMLButtonElement>('.gp-pagination-controls button:last-child')!.click();
    expectVisits(1).flush(null, { status: 500, statusText: 'Server Error' });
    fixture.detectChanges();
    expect(view.querySelector('[role="alert"]')?.textContent).toContain('Không thể tải lịch sử tập luyện');

    view.querySelector<HTMLButtonElement>('.gp-state-box button')!.click();
    expectVisits(1).flush({
      data: {
        content: [{ id: 1, status: 'CHECKED_OUT', checkInTime: '2026-11-01T08:00:00', checkOutTime: null, packageName: 'Gói cũ' }],
        page: 1, size: 10, totalElements: 11, totalPages: 2
      }
    });
    fixture.detectChanges();
    expect(view.querySelector('tbody')?.textContent).toContain('Gói cũ');
  });

  it('distinguishes a missed exit from a completed workout even after staff confirmation', () => {
    expectVisits(0).flush({ data: {
      content: [{ id: 9, status: 'AUTO_CLOSED', checkInTime: '2026-12-01T08:00:00', checkOutTime: null,
        workoutConfirmedAt: '2026-12-01T09:00:00', packageName: 'Gym' }],
      page: 0, size: 10, totalElements: 1, totalPages: 1
    } });
    fixture.detectChanges();
    expect(view.querySelector('.gp-badge-warning')?.textContent).toContain('Tự đóng do thiếu check-out');
  });

  it('shows the QR link when no gym visits exist', () => {
    expectVisits(0).flush({ data: { content: [], page: 0, size: 10, totalElements: 0, totalPages: 0 } });
    fixture.detectChanges();

    expect(view.querySelector('.gp-state-box')?.textContent).toContain('Chưa có buổi tập nào được ghi nhận');
    expect(view.querySelector('.gp-state-box a')?.getAttribute('href')).toBe('/portal/my-qr');
    expect(view.querySelector('table')).toBeNull();
  });
});
