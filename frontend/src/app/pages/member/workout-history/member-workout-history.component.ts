import { DatePipe } from '@angular/common';
import { I18nService } from '../../../core/services/i18n.service';
import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { CheckInDto, PageResponse } from '../../../core/models/api.models';
import { GymApiService, watchGymChanges } from '../../../core/services/gym-api.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { TranslatePipe } from '../../../shared/pipes/translate.pipe';

@Component({
  selector: 'app-member-workout-history',
  standalone: true,
  imports: [DatePipe, PaginationComponent, RouterLink, TranslatePipe],
  templateUrl: './member-workout-history.component.html'
})
export class MemberWorkoutHistoryComponent implements OnInit {
  private readonly i18n = inject(I18nService);
  get visitFormat(): string {
    return this.i18n.lang() === 'vi' ? 'dd/MM/yyyy HH:mm' : 'MM/dd/yyyy h:mm a';
  }

  private readonly gymApi = inject(GymApiService);
  private readonly destroyRef = inject(DestroyRef);
  private page = 0;

  readonly visits = signal<PageResponse<CheckInDto> | null>(null);
  readonly loading = signal(true);
  readonly loadFailed = signal(false);

  constructor() {
    watchGymChanges(() => {
      if (!this.loading()) this.loadVisits(this.page, true);
    });
  }

  ngOnInit(): void {
    this.loadVisits();
  }

  loadVisits(page = this.page, quiet = false): void {
    this.page = page;
    if (!quiet) this.loading.set(true);
    this.loadFailed.set(false);
    this.gymApi.getCheckInHistory({ successfulOnly: true, page, size: 10 })
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.loading.set(false)))
      .subscribe({
        next: (visits) => this.visits.set(visits),
        error: () => this.loadFailed.set(true)
      });
  }
}
