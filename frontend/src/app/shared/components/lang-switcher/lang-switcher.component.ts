import { CommonModule } from '@angular/common';
import { Component, inject } from '@angular/core';
import { I18nService, SupportedLang } from '../../../core/services/i18n.service';

@Component({
  selector: 'app-lang-switcher',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="gp-lang-switcher" role="group" [attr.aria-label]="i18n.t('common.switchLanguage')">
      <button
        type="button"
        class="gp-lang-btn"
        [class.active]="i18n.lang() === 'vi'"
        [attr.aria-pressed]="i18n.lang() === 'vi'"
        (click)="select('vi')"
      >
        VI
      </button>
      <button
        type="button"
        class="gp-lang-btn"
        [class.active]="i18n.lang() === 'en'"
        [attr.aria-pressed]="i18n.lang() === 'en'"
        (click)="select('en')"
      >
        EN
      </button>
    </div>
  `,
  styles: [`
    .gp-lang-switcher {
      display: inline-flex;
      align-items: center;
      padding: 3px;
      border-radius: 999px;
      background: var(--gp-surface-subtle, #f1f5f9);
      border: 1px solid var(--gp-border, #e2e8f0);
      gap: 2px;
      flex-shrink: 0;
    }

    .gp-lang-btn {
      border: none;
      background: transparent;
      color: var(--gp-muted, #64748b);
      font-size: 11.5px;
      font-weight: 700;
      letter-spacing: 0.03em;
      padding: 4px 10px;
      border-radius: 999px;
      cursor: pointer;
      line-height: 1.2;
      transition: background 0.16s ease, color 0.16s ease, box-shadow 0.16s ease;
    }

    .gp-lang-btn:hover {
      color: var(--gp-heading, #0f172a);
    }

    .gp-lang-btn.active {
      background: var(--gp-primary, #1685e8);
      color: #ffffff;
      box-shadow: 0 1px 4px rgba(22, 133, 232, 0.28);
    }
  `]
})
export class LangSwitcherComponent {
  readonly i18n = inject(I18nService);

  select(lang: SupportedLang): void {
    if (this.i18n.lang() !== lang) {
      this.i18n.setLang(lang);
    }
  }
}
