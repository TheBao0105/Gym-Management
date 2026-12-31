import { ReportAnalyticsComponent } from './report-analytics.component';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { of } from 'rxjs';
import { GymApiService } from '../../../core/services/api/gym-api.service';

describe('Operations reporting', () => {
  it('shows the trainer report on screen without print or download actions', () => {
    const api = {
      operations: () => of({ from: '2026-10-01', through: '2026-12-20', expired: 0, renewed: 0, eligibleForReturn: 0, returned: 0,
        seats: 2, reserved: 2, attended: 1, absent: 1, sessionPay: 200000,
        trainers: [{ id: 1, name: 'Minh Anh', lessons: 2, attended: 1, absent: 1, sessionPay: 200000 }] }),
      getRevenueStats: () => of({ monthlyBreakdown: [] }),
      getMemberStats: () => of(null),
      getCheckInStats: () => of(null)
    };
    TestBed.configureTestingModule({
      imports: [ReportAnalyticsComponent], providers: [provideHttpClient(), { provide: GymApiService, useValue: api }]
    });
    const fixture = TestBed.createComponent(ReportAnalyticsComponent);
    fixture.detectChanges();
    const report = fixture.nativeElement.querySelector('section.ops');
    expect(report.querySelector('tbody').textContent).toContain('Minh Anh');
    expect(report.querySelector('button, a[download]')).toBeNull();
  });

  it('keeps trainer pay separate from revenue and handles empty rates', () => {
    TestBed.configureTestingModule({
      imports: [ReportAnalyticsComponent], providers: [provideHttpClient(), { provide: GymApiService, useValue: {} }]
    });
    const page = TestBed.createComponent(ReportAnalyticsComponent).componentInstance;
    page.operations.set({
      from:'2026-10-01', through:'2026-12-20', expired:4, renewed:3, eligibleForReturn:5, returned:2, seats:0, reserved:0,
      attended:8, absent:2, sessionPay:200000, trainers:[]
    });
    page.revenue.set({
      totalRevenue:5000000, currentMonthRevenue:800000, previousMonthRevenue:0, totalReceived:4800000, currentMonthReceived:700000,
      totalSuccessfulTransactions:1, monthlyBreakdown:[{year:2026, month:12, revenue:800000, received:700000, transactionCount:1}] });
    const metrics = Object.fromEntries(page.metrics().map(m => [m.label, m.value]));
    expect(metrics['sessionPay']).toBe(200000);
    expect(metrics['periodRevenue']).toBe(800000);
    expect(metrics['periodReceived']).toBe(700000);
    expect(metrics['afterPt']).toBe(500000);
    expect(metrics['balance']).toBeUndefined();
    expect(metrics['returnRate']).toBe('40.0% (2/5)');
    expect(metrics['renewals']).toBe('75.0% (3/4)');
    expect(metrics['occupancy']).toBe('—');
    expect(metrics['absence']).toBe('20.0% (2/10)');
  });
});
