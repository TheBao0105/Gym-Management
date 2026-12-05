import { Component, input, output, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { TranslatePipe } from '../../pipes/translate.pipe';

@Component({
  selector: 'app-pagination',
  standalone: true,
  imports: [CommonModule, TranslatePipe],
  template: `
    <div class="gp-pagination" *ngIf="totalPages() > 0 && totalElements() > 0">
      <span class="gp-pagination-info tabular-nums">
        {{ 'common.paginationRange' | t: { start: startItem(), end: endItem(), total: totalElements() } }}
      </span>

      <div class="gp-pagination-controls" *ngIf="totalPages() > 1">
        <button
          type="button"
          class="btn btn-secondary btn-sm"
          [disabled]="page() <= 0"
          (click)="goTo(page() - 1)"
        >
          {{ 'common.prevPage' | t }}
        </button>

        <button
          *ngFor="let p of visiblePages()"
          type="button"
          class="btn btn-sm tabular-nums"
          [class.btn-primary]="p === page()"
          [class.btn-secondary]="p !== page()"
          (click)="goTo(p)"
        >
          {{ p + 1 }}
        </button>

        <button
          type="button"
          class="btn btn-secondary btn-sm"
          [disabled]="page() >= totalPages() - 1"
          (click)="goTo(page() + 1)"
        >
          {{ 'common.nextPage' | t }}
        </button>
      </div>
    </div>
  `,
  styles: [`
    .gp-pagination {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 12px;
      padding: 14px 20px;
      border-top: 1px solid var(--gp-border);
      background: #fff;
      border-bottom-left-radius: var(--gp-radius);
      border-bottom-right-radius: var(--gp-radius);
    }
    .gp-pagination-info {
      font-size: 0.8125rem;
      color: var(--gp-muted);
    }
    .gp-pagination-controls {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-wrap: wrap;
    }
  `]
})
export class PaginationComponent {
  page = input<number>(0);
  size = input<number>(10);
  totalElements = input<number>(0);
  totalPages = input<number>(0);
  pageChange = output<number>();

  startItem = computed(() => {
    if (this.totalElements() === 0) return 0;
    return this.page() * this.size() + 1;
  });

  endItem = computed(() => Math.min((this.page() + 1) * this.size(), this.totalElements()));

  visiblePages = computed(() => {
    const total = this.totalPages();
    const current = this.page();
    const pages: number[] = [];
    const start = Math.max(0, current - 2);
    const end = Math.min(total - 1, current + 2);
    for (let i = start; i <= end; i++) {
      pages.push(i);
    }
    return pages;
  });

  goTo(nextPage: number): void {
    if (nextPage < 0 || nextPage >= this.totalPages() || nextPage === this.page()) return;
    this.pageChange.emit(nextPage);
  }
}
