import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { EMPTY, Subject, catchError, finalize, takeUntil } from 'rxjs';
import { ChatMessageDto } from '../models/api.models';
import { AuthService } from './auth.service';
import { GymApiService } from './api/gym-api.service';
import { I18nService } from './ui/i18n.service';

export interface UiChatMessage {
  id: string;
  sender: 'user' | 'bot';
  text: string;
  html: string;
  timestamp: string;
  sources?: string[];
  suggestions?: string[];
  isError?: boolean;
}

@Injectable({
  providedIn: 'root'
})
export class AiChatbotService {
  private readonly gymApi = inject(GymApiService);
  private readonly i18n = inject(I18nService);
  private readonly auth = inject(AuthService);

  readonly messages = signal<UiChatMessage[]>([this.buildWelcomeMessage()]);
  readonly isTyping = signal(false);
  readonly isLoadingHistory = signal(false);
  readonly busy = computed(() => this.isTyping() || this.isLoadingHistory());
  readonly historyLoaded = signal(false);
  readonly scrollTrigger = signal(0);
  private readonly accountChanged = new Subject<void>();
  private lastWelcomeLang = this.i18n.lang();
  private activeUserId: string | null = this.auth.currentUser()?.id ?? null;

  constructor() {
    effect(() => {
      const lang = this.i18n.lang();
      if (lang !== this.lastWelcomeLang) {
        this.lastWelcomeLang = lang;
        const current = untracked(() => this.messages());
        if (current.length === 1 && current[0].id === 'welcome-0') {
          this.messages.set([untracked(() => this.buildWelcomeMessage())]);
        }
      }
    });

    effect(() => {
      const nextUserId = this.auth.currentUser()?.id ?? null;
      if (nextUserId !== this.activeUserId) {
        this.accountChanged.next();
        this.activeUserId = nextUserId;
        this.historyLoaded.set(false);
        this.messages.set([untracked(() => this.buildWelcomeMessage())]);
      }
    });
  }

  loadHistory(force = false): void {
    if ((this.historyLoaded() && !force) || this.busy()) return;
    this.isLoadingHistory.set(true);

    this.gymApi
      .getAiCoachHistory(0, 50)
      .pipe(
        takeUntil(this.accountChanged),
        catchError(() => {
          this.historyLoaded.set(false);
          return EMPTY;
        }),
        finalize(() => this.isLoadingHistory.set(false))
      )
      .subscribe((page) => {
        if (!page) return;
        this.historyLoaded.set(true);
        const items = [...(page.content || [])].sort((a, b) => {
          const timeDiff = new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime();
          if (timeDiff !== 0) return timeDiff;
          return (Number(a.id) || 0) - (Number(b.id) || 0);
        });
        if (items.length === 0) {
          this.messages.set([this.buildWelcomeMessage()]);
        } else {
          this.messages.set(items.map((dto) => this.mapDto(dto)));
        }
        this.bumpScroll();
      });
  }

  sendMessage(userText: string): boolean {
    const trimmed = userText.trim();
    if (!trimmed || this.busy()) return false;

    const nowTime = this.i18n.formatTime(new Date().toISOString());
    const optimisticUser: UiChatMessage = {
      id: 'tmp-usr-' + Date.now(),
      sender: 'user',
      text: trimmed,
      html: this.formatText(trimmed, false),
      timestamp: nowTime
    };

    this.messages.update((prev) => [...prev, optimisticUser]);
    this.isTyping.set(true);
    this.bumpScroll();

    this.gymApi
      .chatAiCoach(trimmed)
      .pipe(takeUntil(this.accountChanged), finalize(() => this.isTyping.set(false)))
      .subscribe({
        next: (res) => {
          this.messages.update((prev) => {
            const withoutTemp = prev.filter((m) => m.id !== optimisticUser.id);
            return [...withoutTemp, this.mapDto(res.userMessage), this.mapDto(res.aiMessage)];
          });
          this.bumpScroll();
        },
        error: (err) => {
          const msg = err?.error?.message || this.i18n.t('aiCoach.errNoResponse');
          this.messages.update((prev) => [
            ...prev,
            {
              id: 'err-' + Date.now(),
              sender: 'bot',
              text: msg,
              html: this.formatText(msg, false),
              timestamp: this.i18n.formatTime(new Date().toISOString()),
              isError: true
            }
          ]);
          this.bumpScroll();
        }
      });
    return true;
  }

  clearHistory(): void {
    if (this.busy()) return;
    this.isLoadingHistory.set(true);
    this.gymApi
      .clearAiCoachHistory()
      .pipe(
        takeUntil(this.accountChanged),
        catchError(() => EMPTY),
        finalize(() => this.isLoadingHistory.set(false))
      )
      .subscribe(() => {
        this.historyLoaded.set(true);
        this.messages.set([this.buildWelcomeMessage()]);
        this.bumpScroll();
      });
  }

  private formatText(text: string, isAnswer: boolean): string {
    let html = text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    if (isAnswer) {
      html = html
        .replace(/^[ \t]*[-*][ \t]+/gm, '• ')
        .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
        .replace(/\*(.+?)\*/g, '<em>$1</em>');
    }
    return html.replace(/\r?\n/g, '<br>');
  }

  private buildWelcomeMessage(): UiChatMessage {
    const text = this.i18n.t('aiCoach.welcomeText');
    return {
      id: 'welcome-0',
      sender: 'bot',
      text,
      html: this.formatText(text, true),
      timestamp: this.i18n.formatTime(new Date().toISOString()),
      suggestions: [
        this.i18n.t('aiCoach.choosePlan'),
        this.i18n.t('aiCoach.checkIn'),
        this.i18n.t('aiCoach.sug1'),
        this.i18n.t('aiCoach.sug2'),
        this.i18n.t('aiCoach.sug3'),
        this.i18n.t('aiCoach.sug4')
      ]
    };
  }

  private bumpScroll(): void {
    this.scrollTrigger.update((v) => v + 1);
  }

  private mapDto(dto: ChatMessageDto): UiChatMessage {
    return {
      id: String(dto.id),
      sender: dto.sender === 'USER' ? 'user' : 'bot',
      text: dto.content,
      html: this.formatText(dto.content, dto.sender === 'AI'),
      sources: dto.sender === 'AI' ? dto.sources : undefined,
      timestamp: this.i18n.formatTime(dto.createdAt)
    };
  }
}
