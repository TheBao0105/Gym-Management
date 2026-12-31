import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { Injectable, PLATFORM_ID, computed, inject, signal } from '@angular/core';
import enDict from '../../../../assets/i18n/en.json';
import viDict from '../../../../assets/i18n/vi.json';
import { StorageService } from '../storage.service';
import type { BookingStatus, MembershipDto, PaymentDto, PaymentStatus } from '../../models/api.models';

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
  paymentMethod(payment: PaymentDto): string {
    if (payment.provider === 'DEMO') return this.t('payment.methodDemo');
    const keys = {
      MB_BANK: 'payment.methodLabelMb', CASH: 'payment.methodLabelCash',
      BANK_TRANSFER: 'payment.methodLabelTransfer', VIETQR: 'payment.methodLabelVietQr'
    };
    return this.t(keys[payment.method]);
  }

  attendanceStatus(booking: { workoutConfirmed?: boolean; hasCheckIn?: boolean; hasCheckOut?: boolean }): string {
    if (booking.workoutConfirmed) return this.t(booking.hasCheckOut ? 'checkin.successful' : 'checkin.waitCheckout');
    if (booking.hasCheckOut) return this.t('booking.checkedOut');
    return this.t(booking.hasCheckIn ? 'booking.awaitingCheckout' : 'booking.noCheckIn');
  }

  bookingStatus(status: BookingStatus): string {
    const keys = {
      BOOKED: 'booking.statusBooked', COMPLETED: 'booking.statusCompleted',
      NO_SHOW: 'booking.statusNoShow', CANCELLED: 'booking.statusCancelled'
    };
    return this.t(keys[status]);
  }

  private readonly gymDate = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' });

  todayIsoDate(now = new Date()): string {
    return this.gymDate.format(now);
  }

  ptReportStatus(report: BookingStatus, checkedOut = false): string {
    if (report === 'NO_SHOW') return this.t('ptPortal.absenceReportedAwaitingAdminVeri');
    return this.t(checkedOut ? 'ptPortal.awaitingStaff' : 'ptPortal.awaitingCheckout');
  }

  membershipStatus(item: MembershipDto, today = this.todayIsoDate()): string {
    if (item.awaitingConfirmation) return this.t('memberPay.awaitingConsent');
    if (item.status === 'EXPIRED' && !item.startDate) return this.t('memberPay.orderExpired');
    if (item.status === 'ACTIVE') {
      if (item.endDate && item.endDate < today) return this.t('membership.statusExpired');
      if (item.startDate && item.startDate > today) return this.t('membership.statusFutureRenewal');
      if (item.frozenUntil && item.frozenUntil >= today) {
        return this.t('memberPay.frozenUntil') + ' ' + this.formatDate(item.frozenUntil);
      }
    }
    const keys = {
      ACTIVE: 'membership.statusActive', PENDING: 'membership.statusPending',
      EXPIRED: 'membership.statusExpired', CANCELLED: 'membership.statusCancelled'
    };
    return this.t(keys[item.status]);
  }

  paymentStatus(status: PaymentStatus, membershipStatus?: PaymentDto['membershipStatus'], simulatedRefund = false): string {
    if (status === 'REFUNDED' && simulatedRefund) return this.t('payment.legacySimulation');
    if (status === 'FAILED' && membershipStatus === 'CANCELLED') return this.t('memberPay.cancelledOrder');
    const keys = {
      SUCCESS: 'payment.statusSuccess', PENDING: 'payment.statusPending',
      REVIEW_REQUIRED: 'payment.statusReview', EXPIRED: 'payment.statusExpired',
      FAILED: 'payment.statusFailed', REFUND_PENDING: 'payment.statusRefundPending',
      REFUNDED: 'payment.statusRefunded'
    };
    return keys[status] ? this.t(keys[status]) : status;
  }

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

  formatTimeRange(start: string, end: string): string {
    const endDate = start.slice(0, 10) === end.slice(0, 10) ? '' : this.formatDate(end) + ' · ';
    return `${this.formatTime(start)} – ${endDate}${this.formatTime(end)}`;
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
      const docTitle = this.t('app.documentTitle');
      if (docTitle) {
        this.doc.title = docTitle;
      }
    }
  }
}
