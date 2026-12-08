import {
  Component,
  OnInit,
  OnDestroy,
  AfterViewInit,
  ViewChild,
  ElementRef,
  PLATFORM_ID,
  effect,
  inject,
  signal
} from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AiChatbotService } from '../../core/services/ai-chatbot.service';
import { ConfirmDialogComponent } from '../../shared/components/confirm-dialog/confirm-dialog.component';
import { TranslatePipe } from '../../shared/pipes/translate.pipe';

@Component({
  selector: 'app-ai-coach-page',
  standalone: true,
  imports: [CommonModule, FormsModule, ConfirmDialogComponent, TranslatePipe],
  template: `
    <div class="gp-page gp-ai-page">
      <div class="gp-page-header">
        <div>
          <h1 class="gp-page-title">{{ 'aiCoach.title' | t }}</h1>
          <p class="gp-page-subtitle">{{ 'aiCoach.pageSubtitle' | t }}</p>
        </div>
        <button
          type="button"
          class="btn btn-secondary btn-sm"
          (click)="clearConfirmOpen.set(true)"
          [disabled]="chatbot.isLoadingHistory() || chatbot.isTyping()"
        >
          {{ 'aiCoach.clearHistoryBtn' | t }}
        </button>
      </div>

      <div class="gp-alert gp-alert-info" style="margin-bottom: 14px;">
        <span>
          <strong>{{ 'aiCoach.medicalNoticeStrong' | t }}</strong> {{ 'aiCoach.medicalNoticeText' | t }}
        </span>
      </div>

      <div class="gp-card gp-ai-shell">
        <div class="gp-ai-messages" #chatBody>
          <div class="gp-chat-loading" *ngIf="chatbot.isLoadingHistory()">
            <span class="gp-spinner"></span> {{ 'aiCoach.loadingHistory' | t }}
          </div>

          <div
            *ngFor="let msg of chatbot.messages()"
            class="gp-msg-row"
            [class.is-user]="msg.sender === 'user'"
          >
            <div class="gp-msg-avatar" *ngIf="msg.sender === 'bot'">AI</div>
            <div class="gp-msg-bubble" [class.is-error]="msg.isError">
              <div class="gp-msg-text" [innerHTML]="formatMessage(msg.text)"></div>
              <div class="gp-msg-time tabular-nums">{{ msg.timestamp }}</div>

              <div class="gp-msg-suggestions" *ngIf="msg.suggestions?.length">
                <button
                  *ngFor="let sug of msg.suggestions"
                  type="button"
                  class="gp-sug-chip"
                  (click)="sendPrompt(sug)"
                >
                  {{ sug }}
                </button>
              </div>
            </div>
          </div>

          <div class="gp-msg-row" *ngIf="chatbot.isTyping()">
            <div class="gp-msg-avatar">AI</div>
            <div class="gp-msg-bubble">
              <div class="gp-typing-dots"><span></span><span></span><span></span></div>
            </div>
          </div>
        </div>

        <form class="gp-ai-input-bar" (ngSubmit)="onSend()">
          <input
            type="text"
            class="gp-input"
            [(ngModel)]="promptText"
            name="aiPromptInput"
            [placeholder]="'aiCoach.pageInputPlaceholder' | t"
            autocomplete="off"
          />
          <button
            type="submit"
            class="btn btn-primary"
            [disabled]="!promptText.trim() || chatbot.isTyping()"
          >
            {{ (chatbot.isTyping() ? 'aiCoach.replyingBtn' : 'aiCoach.sendQuestionBtn') | t }}
          </button>
        </form>
      </div>

      <app-confirm-dialog
        [open]="clearConfirmOpen()"
        [title]="'aiCoach.clearDialogTitle' | t"
        [message]="'aiCoach.clearDialogMsg' | t"
        [confirmText]="'aiCoach.clearDialogConfirm' | t"
        variant="danger"
        (cancelled)="clearConfirmOpen.set(false)"
        (confirmed)="confirmClear()"
      ></app-confirm-dialog>
    </div>
  `,
  styles: [`
    .gp-ai-page {
      display: flex;
      flex-direction: column;
      height: calc(100vh - 64px);
    }
    .gp-ai-shell {
      flex: 1;
      min-height: 360px;
      display: flex;
      flex-direction: column;
      overflow: hidden;
    }
    .gp-ai-messages {
      flex: 1;
      min-height: 0;
      overflow-y: auto;
      padding: 20px;
      background: #f8fafc;
      display: flex;
      flex-direction: column;
      gap: 14px;
    }
    .gp-chat-loading {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 8px;
      color: var(--gp-muted);
      font-size: 0.875rem;
    }
    .gp-msg-row {
      display: flex;
      align-items: flex-start;
      gap: 10px;
    }
    .gp-msg-row.is-user {
      justify-content: flex-end;
    }
    .gp-msg-avatar {
      width: 32px;
      height: 32px;
      border-radius: 10px;
      background: #101827;
      color: #ffffff;
      font-size: 0.75rem;
      font-weight: 700;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }
    .gp-msg-bubble {
      max-width: 74%;
      padding: 12px 16px;
      border-radius: 14px;
      background: #ffffff;
      border: 1px solid var(--gp-border);
      font-size: 0.9rem;
      line-height: 1.55;
      color: var(--gp-text);
    }
    .gp-msg-row.is-user .gp-msg-bubble {
      background: #2563eb;
      border-color: #2563eb;
      color: #ffffff;
    }
    .gp-msg-bubble.is-error {
      background: var(--gp-danger-bg);
      border-color: var(--gp-danger-border);
      color: var(--gp-danger-text);
    }
    .gp-msg-time {
      font-size: 0.7rem;
      opacity: 0.7;
      margin-top: 6px;
      text-align: right;
    }
    .gp-msg-suggestions {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-top: 12px;
    }
    .gp-sug-chip {
      font-size: 0.78rem;
      padding: 6px 12px;
      border-radius: 999px;
      border: 1px solid var(--gp-primary-border);
      background: var(--gp-primary-soft);
      color: var(--gp-primary-dark);
      cursor: pointer;
      font-weight: 500;
    }
    .gp-sug-chip:hover {
      background: #dbeafe;
    }
    .gp-ai-input-bar {
      padding: 14px 16px;
      background: #ffffff;
      border-top: 1px solid var(--gp-border);
      display: flex;
      gap: 10px;
    }
    .gp-typing-dots {
      display: inline-flex;
      gap: 5px;
      padding: 4px;
    }
    .gp-typing-dots span {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: #94a3b8;
      animation: gpAiBounce 1.2s infinite ease-in-out;
    }
    .gp-typing-dots span:nth-child(2) { animation-delay: 0.2s; }
    .gp-typing-dots span:nth-child(3) { animation-delay: 0.4s; }
    @keyframes gpAiBounce {
      0%, 80%, 100% { transform: scale(0.7); opacity: 0.5; }
      40% { transform: scale(1); opacity: 1; }
    }
    @media (max-width: 768px) {
      .gp-ai-page { height: calc(100vh - 126px); }
      .gp-msg-bubble { max-width: 88%; }
    }
  `]
})
export class AiCoachPageComponent implements OnInit, AfterViewInit, OnDestroy {
  readonly chatbot = inject(AiChatbotService);
  private readonly platformId = inject(PLATFORM_ID);

  @ViewChild('chatBody') private chatBody?: ElementRef<HTMLDivElement>;

  promptText = '';
  clearConfirmOpen = signal(false);
  private scrollTimers: Array<ReturnType<typeof setTimeout>> = [];

  constructor() {
    effect(() => {
      this.chatbot.messages();
      this.chatbot.isTyping();
      this.chatbot.isLoadingHistory();
      this.chatbot.scrollTrigger();
      this.scheduleScrollToBottom();
    });
  }

  ngOnInit(): void {
    this.chatbot.loadHistory();
  }

  ngAfterViewInit(): void {
    this.scheduleScrollToBottom();
  }

  ngOnDestroy(): void {
    this.clearScrollTimers();
  }

  onSend(): void {
    if (!this.promptText.trim()) return;
    this.chatbot.sendMessage(this.promptText);
    this.promptText = '';
  }

  sendPrompt(text: string): void {
    this.chatbot.sendMessage(text);
  }

  confirmClear(): void {
    this.clearConfirmOpen.set(false);
    this.chatbot.clearHistory();
  }

  formatMessage(raw: string): string {
    const escaped = raw
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;');
    return escaped
      .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
      .replace(/\*(.+?)\*/g, '<em>$1</em>')
      .replace(/\n/g, '<br>');
  }

  private scheduleScrollToBottom(): void {
    this.scrollToBottomNow();
    if (!isPlatformBrowser(this.platformId)) return;
    this.clearScrollTimers();
    this.scrollTimers.push(
      setTimeout(() => this.scrollToBottomNow(), 0),
      setTimeout(() => this.scrollToBottomNow(), 60)
    );
  }

  private scrollToBottomNow(): void {
    const el = this.chatBody?.nativeElement;
    if (el) {
      el.scrollTop = el.scrollHeight;
    }
  }

  private clearScrollTimers(): void {
    for (const timer of this.scrollTimers) {
      clearTimeout(timer);
    }
    this.scrollTimers = [];
  }
}
