import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { PACKAGE_CATALOG, PackageCategory, PublicPackage } from '../../core/models/api.models';
import { AuthService } from '../../core/services/auth.service';
import { GymApiService } from '../../core/services/api/gym-api.service';
import { I18nService } from '../../core/services/ui/i18n.service';
import { LangSwitcherComponent } from '../../shared/components/lang-switcher/lang-switcher.component';
import { TranslatePipe } from '../../shared/pipes/translate.pipe';

@Component({
  selector: 'app-catalog',
  imports: [RouterLink, LangSwitcherComponent, TranslatePipe],
  templateUrl: './catalog.component.html',
  styleUrl: './catalog.component.scss'
})
export class CatalogComponent {
  private readonly api = inject(GymApiService);
  private readonly destroyRef = inject(DestroyRef);
  readonly auth = inject(AuthService);
  readonly i18n = inject(I18nService);
  readonly home = inject(ActivatedRoute).snapshot.routeConfig?.path === '';
  readonly loading = signal(false);
  readonly failed = signal(false);
  readonly packages = signal<PublicPackage[]>([]);
  readonly category = signal<PackageCategory | null>(null);
  readonly categories = computed(() => PACKAGE_CATALOG.filter(tier => this.packages().some(p => p.category === tier)));
  readonly offers = computed(() => this.packages().filter(p => !this.category() || p.category === this.category()));

  constructor() {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.api.getPublicPackages().pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false))
    ).subscribe({
      next: plans => this.packages.set(plans),
      error: () => this.failed.set(true)
    });
  }
}
