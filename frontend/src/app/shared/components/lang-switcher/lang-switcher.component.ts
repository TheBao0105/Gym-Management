import { Component, inject } from '@angular/core';
import { I18nService, SupportedLang } from '../../../core/services/ui/i18n.service';

@Component({
  selector: 'app-lang-switcher',
  templateUrl: './lang-switcher.component.html',
  styleUrl: './lang-switcher.component.scss'
})
export class LangSwitcherComponent {
  readonly i18n = inject(I18nService);

  select(lang: SupportedLang): void {
    if (this.i18n.lang() !== lang) {
      this.i18n.setLang(lang);
    }
  }
}
