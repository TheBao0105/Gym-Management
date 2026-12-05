import { Injectable, effect, inject, signal } from '@angular/core';
import { catchError, finalize, of } from 'rxjs';
import { ChatMessageDto } from '../models/api.models';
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

  readonly messages = signal<UiChatMessage[]>([this.buildWelcomeMessage()]);
  readonly isTyping = signal(false);
  readonly isLoadingHistory = signal(false);
  readonly historyLoaded = signal(false);
  readonly errorMessage = signal<string | null>(null);

  constructor() {
    effect(() => {
      this.i18n.lang();
      const current = this.messages();
      if (current.length === 1 && current[0].id === 'welcome-0') {
        this.messages.set([this.buildWelcomeMessage()]);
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
        const items = [...(page.content || [])].sort(
          (a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime()
        );
        if (items.length === 0) {
          this.messages.set([this.buildWelcomeMessage()]);
        } else {
          this.messages.set(items.map((dto) => this.mapDto(dto)));
        }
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

    this.gymApi
      .chatAiCoach(trimmed)
      .pipe(finalize(() => this.isTyping.set(false)))
      .subscribe({
        next: (res) => {
          this.messages.update((prev) => {
            const withoutTemp = prev.filter((m) => m.id !== optimisticUser.id);
            return [...withoutTemp, this.mapDto(res.userMessage), this.mapDto(res.aiMessage)];
          });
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

  private mapDto(dto: ChatMessageDto): UiChatMessage {
    return {
      id: String(dto.id),
      sender: dto.sender === 'USER' ? 'user' : 'bot',
      text: dto.content,
      timestamp: this.i18n.formatTime(dto.createdAt)
    };
  }
}
