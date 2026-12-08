import { Injectable, effect, inject, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import { ChatMessageDto } from '../models/api.models';
import { AuthService } from './auth.service';
import { GymApiService } from './gym-api.service';
import { I18nService } from './i18n.service';

export interface UiChatMessage {
  id: string;
  sender: 'user' | 'bot';
  text: string;
  timestamp: string;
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
  private readonly router = inject(Router);

  readonly messages = signal<UiChatMessage[]>([this.buildWelcomeMessage()]);
  readonly isTyping = signal(false);
  readonly isLoadingHistory = signal(false);
  readonly historyLoaded = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly scrollTrigger = signal(0);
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
        this.activeUserId = nextUserId;
        this.historyLoaded.set(false);
        this.errorMessage.set(null);
        this.messages.set([untracked(() => this.buildWelcomeMessage())]);
      }
    });
  }

  loadHistory(force = false): void {
    if ((this.historyLoaded() && !force) || this.isLoadingHistory()) return;
    this.isLoadingHistory.set(true);
    this.errorMessage.set(null);

    this.gymApi
      .getAiCoachHistory(0, 50)
      .pipe(
        catchError((err) => {
          this.errorMessage.set(err?.error?.message || this.i18n.t('aiCoach.errLoadHistory'));
          return of(null);
        }),
        finalize(() => {
          this.isLoadingHistory.set(false);
          this.historyLoaded.set(true);
        })
      )
      .subscribe((page) => {
        if (!page) return;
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

  sendMessage(userText: string): void {
    const trimmed = userText.trim();
    if (!trimmed || this.isTyping()) return;

    this.errorMessage.set(null);
    const nowTime = this.i18n.formatTime(new Date().toISOString());
    const optimisticUser: UiChatMessage = {
      id: 'tmp-usr-' + Date.now(),
      sender: 'user',
      text: trimmed,
      timestamp: nowTime
    };

    this.messages.update((prev) => [...prev, optimisticUser]);
    this.isTyping.set(true);
    this.bumpScroll();

    const currentUser = this.auth.currentUser();
    const parsedMemberId = currentUser?.memberId ? Number(currentUser.memberId) : null;

    this.gymApi
      .chatAiCoach(trimmed, {
        memberId: Number.isFinite(parsedMemberId) ? parsedMemberId : null,
        currentRoute: this.router.url
      })
      .pipe(finalize(() => this.isTyping.set(false)))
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
          this.errorMessage.set(msg);
          this.messages.update((prev) => [
            ...prev,
            {
              id: 'err-' + Date.now(),
              sender: 'bot',
              text: msg,
              timestamp: this.i18n.formatTime(new Date().toISOString()),
              isError: true
            }
          ]);
          this.bumpScroll();
        }
      });
  }

  clearHistory(): void {
    if (this.isLoadingHistory()) return;
    this.isLoadingHistory.set(true);
    this.gymApi
      .clearAiCoachHistory()
      .pipe(finalize(() => this.isLoadingHistory.set(false)))
      .subscribe({
        next: () => {
          this.messages.set([this.buildWelcomeMessage()]);
          this.errorMessage.set(null);
          this.bumpScroll();
        },
        error: (err) => {
          this.errorMessage.set(err?.error?.message || this.i18n.t('aiCoach.errClearHistory'));
        }
      });
  }

  private buildWelcomeMessage(): UiChatMessage {
    return {
      id: 'welcome-0',
      sender: 'bot',
      text: this.i18n.t('aiCoach.welcomeText'),
      timestamp: this.i18n.formatTime(new Date().toISOString()),
      suggestions: [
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
      timestamp: this.i18n.formatTime(dto.createdAt)
    };
  }
}
