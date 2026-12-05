import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { Injectable, PLATFORM_ID, computed, inject, signal } from '@angular/core';
import enDict from '../../../assets/i18n/en.json';
import viDict from '../../../assets/i18n/vi.json';
import { StorageService } from './storage.service';

export type SupportedLang = 'vi' | 'en';

export const GYMPRO_LANG_STORAGE_KEY = 'gympro_lang';

type TranslationNode = string | { [key: string]: TranslationNode };

const DICTIONARIES: Record<SupportedLang, Record<string, TranslationNode>> = {
  vi: viDict as Record<string, TranslationNode>,
  en: enDict as Record<string, TranslationNode>
};

@Injectable({
  providedIn: 'root'
})
export class I18nService {
  private readonly storage = inject(StorageService);
  private readonly platformId = inject(PLATFORM_ID);
  private readonly doc = inject(DOCUMENT, { optional: true });
  private readonly isBrowser = isPlatformBrowser(this.platformId);

  readonly lang = signal<SupportedLang>('vi');
  readonly locale = computed<string>(() => (this.lang() === 'en' ? 'en-US' : 'vi-VN'));

  constructor() {
    const saved = this.storage.getItem(GYMPRO_LANG_STORAGE_KEY);
    const initial = this.normalizeLang(saved);
    this.lang.set(initial);
    if (saved !== initial && saved !== null) {
      this.storage.setItem(GYMPRO_LANG_STORAGE_KEY, initial);
    }
    this.syncDocumentMetadata(initial);
  }

  setLang(next: SupportedLang | string): void {
    const normalized = this.normalizeLang(next);
    this.lang.set(normalized);
    this.storage.setItem(GYMPRO_LANG_STORAGE_KEY, normalized);
    this.syncDocumentMetadata(normalized);
  }

  toggleLang(): void {
    this.setLang(this.lang() === 'vi' ? 'en' : 'vi');
  }

  t(key: string, params?: Record<string, string | number | null | undefined>): string {
    const current = this.lang();
    if (!key) {
      return '';
    }

    let template = this.lookup(DICTIONARIES[current], key);
    if (template === null && current !== 'vi') {
      template = this.lookup(DICTIONARIES.vi, key);
    }
    if (template === null) {
      return key;
    }

    if (!params) {
      return template;
    }

    return template.replace(/\{\{\s*(\w+)\s*\}\}/g, (_match, token: string) => {
      const value = params[token];
      return value === undefined || value === null ? '' : String(value);
    });
  }

  formatCurrencyVnd(amount: number | null | undefined): string {
    const val = Number(amount || 0);
    const formatted = val.toLocaleString(this.locale(), { maximumFractionDigits: 0 });
    return this.lang() === 'en' ? `${formatted} VND` : `${formatted} đ`;
  }

  formatDate(iso: string, options?: Intl.DateTimeFormatOptions): string {
    try {
      const d = new Date(iso);
      if (Number.isNaN(d.getTime())) return iso;
      return d.toLocaleDateString(this.locale(), options);
    } catch {
      return iso;
    }
  }

  formatDateTime(iso: string): string {
    try {
      const d = new Date(iso);
      if (Number.isNaN(d.getTime())) return iso;
      return d.toLocaleString(this.locale(), { dateStyle: 'short', timeStyle: 'short' });
    } catch {
      return iso;
    }
  }

  formatTime(iso: string): string {
    try {
      const d = new Date(iso);
      if (Number.isNaN(d.getTime())) return iso;
      return d.toLocaleTimeString(this.locale(), { hour: '2-digit', minute: '2-digit' });
    } catch {
      return iso;
    }
  }

  shortWeekday(dayOfWeek: number): string {
    return this.t(`common.weekdaysShort.${dayOfWeek}`);
  }

  private normalizeLang(raw: string | null | undefined): SupportedLang {
    if (!raw) return 'vi';
    const clean = raw.trim().toLowerCase();
    return clean === 'en' ? 'en' : 'vi';
  }

  private lookup(root: Record<string, TranslationNode>, path: string): string | null {
    const segments = path.split('.');
    let cursor: TranslationNode | undefined = root;
    for (const seg of segments) {
      if (cursor === null || cursor === undefined || typeof cursor !== 'object') {
        return null;
      }
      cursor = cursor[seg];
    }
    return typeof cursor === 'string' ? cursor : null;
  }

  private syncDocumentMetadata(lang: SupportedLang): void {
    if (!this.doc) {
      return;
    }
    if (this.doc.documentElement) {
      this.doc.documentElement.lang = lang;
    }
    if (this.isBrowser) {
      const docTitle = this.lookup(DICTIONARIES[lang], 'app.documentTitle');
      if (docTitle) {
        this.doc.title = docTitle;
      }
    }
  }
}
