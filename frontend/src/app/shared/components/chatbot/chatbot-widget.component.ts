import {
  Component,
  OnDestroy,
  PLATFORM_ID,
  effect,
  inject,
  signal,
  ViewChild,
  ElementRef
} from '@angular/core';
import { CommonModule, isPlatformBrowser } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AiChatbotService } from '../../../core/services/ai-chatbot.service';
import { TranslatePipe } from '../../pipes/translate.pipe';

@Component({
  selector: 'app-chatbot-widget',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, TranslatePipe],
  template: `
    <button
      type="button"
      class="gp-chat-launcher"
      (click)="toggleChat()"
      [class.active]="isOpen()"
      [attr.title]="'aiCoach.launcherTitle' | t"
    >
      <span class="gp-chat-launcher-icon">{{ isOpen() ? '✕' : '✨' }}</span>
      <span class="gp-chat-launcher-label" *ngIf="!isOpen()">{{ 'navigation.aiCoach' | t }}</span>
    </button>

    <div class="gp-chat-window" *ngIf="isOpen()">
      <div class="gp-chat-header">
        <div class="gp-chat-bot-info">
          <div class="gp-chat-avatar">AI</div>
          <div>
            <div class="gp-chat-title">{{ 'aiCoach.title' | t }}</div>
            <div class="gp-chat-subtitle">{{ 'aiCoach.widgetSubtitle' | t }}</div>
          </div>
        </div>
        <div class="gp-chat-header-actions">
          <a routerLink="/ai-coach" (click)="isOpen.set(false)" class="gp-chat-link" [attr.title]="'aiCoach.expandTitle' | t">
            {{ 'aiCoach.expandBtn' | t }}
          </a>
          <button type="button" class="gp-chat-close" (click)="toggleChat()" [attr.aria-label]="'aiCoach.closeChatAria' | t">✕</button>
        </div>
      </div>

      <div class="gp-chat-body" #scrollContainer>
        <div class="gp-chat-loading" *ngIf="chatbot.isLoadingHistory()">
          <span class="gp-spinner"></span> {{ 'aiCoach.loadingHistoryShort' | t }}
        </div>

        <div
          *ngFor="let msg of chatbot.messages()"
          class="gp-bubble-row"
          [class.row-user]="msg.sender === 'user'"
          [class.row-bot]="msg.sender === 'bot'"
        >
          <div class="gp-bubble" [class.bubble-error]="msg.isError">
            <div class="gp-bubble-text" [innerHTML]="formatMessage(msg.text)"></div>
            <div class="gp-bubble-time tabular-nums">{{ msg.timestamp }}</div>

            <div class="gp-suggestions" *ngIf="msg.suggestions?.length">
              <button
                *ngFor="let sug of msg.suggestions"
                type="button"
                class="gp-suggestion-btn"
                (click)="sendSuggestion(sug)"
              >
                {{ sug }}
              </button>
            </div>
          </div>
        </div>

        <div class="gp-bubble-row row-bot" *ngIf="chatbot.isTyping()">
          <div class="gp-bubble">
            <div class="gp-typing-dots">
              <span></span><span></span><span></span>
            </div>
          </div>
        </div>
      </div>

      <form class="gp-chat-footer" (ngSubmit)="sendCurrentMessage()">
        <input
          type="text"
          class="gp-input"
          [(ngModel)]="inputText"
          name="widgetChatInput"
          [placeholder]="'aiCoach.widgetInputPlaceholder' | t"
          autocomplete="off"
        />
        <button
          type="submit"
          class="btn btn-primary btn-sm"
          [disabled]="!inputText.trim() || chatbot.isTyping()"
        >
          {{ 'aiCoach.sendShortBtn' | t }}
        </button>
      </form>
    </div>
  `,
  styles: [`
    .gp-chat-launcher {
      position: fixed;
      bottom: 24px;
      right: 24px;
      z-index: 900;
      display: inline-flex;
      align-items: center;
      gap: 8px;
      padding: 11px 18px;
      border-radius: 999px;
      border: 1px solid var(--gp-primary-hover);
      background: var(--gp-primary);
      color: #ffffff;
      font-weight: 600;
      font-size: 0.875rem;
      cursor: pointer;
      box-shadow: 0 8px 22px rgba(22, 133, 232, 0.28);
      transition: transform 0.15s ease, background 0.15s ease;
    }
    .gp-chat-launcher:hover {
      background: var(--gp-primary-hover);
      transform: translateY(-2px);
    }
    .gp-chat-launcher.active {
      padding: 11px 15px;
      background: var(--gp-primary-dark);
      border-color: var(--gp-primary-dark);
    }
    .gp-chat-window {
      position: fixed;
      bottom: 80px;
      right: 24px;
      width: 380px;
      max-width: calc(100vw - 24px);
      height: 520px;
      max-height: calc(100vh - 110px);
      z-index: 910;
      background: #ffffff;
      border: 1px solid var(--gp-border);
      border-radius: 16px;
      box-shadow: 0 20px 48px rgba(16, 24, 39, 0.16);
      display: flex;
      flex-direction: column;
      overflow: hidden;
    }
    .gp-chat-header {
      background: var(--gp-primary-dark);
      color: #ffffff;
      padding: 14px 16px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
    }
    .gp-chat-bot-info {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .gp-chat-avatar {
      width: 34px;
      height: 34px;
      border-radius: 10px;
      background: var(--gp-primary);
      color: #ffffff;
      font-weight: 700;
      font-size: 0.8125rem;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .gp-chat-title {
      font-weight: 600;
      font-size: 0.9375rem;
    }
    .gp-chat-subtitle {
      font-size: 0.75rem;
      color: #94a3b8;
    }
    .gp-chat-header-actions {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .gp-chat-link {
      font-size: 0.75rem;
      color: #bfdbfe;
      text-decoration: none;
      padding: 4px 8px;
      border-radius: 6px;
      background: rgba(255, 255, 255, 0.08);
    }
    .gp-chat-link:hover {
      background: rgba(255, 255, 255, 0.16);
    }
    .gp-chat-close {
      background: transparent;
      border: none;
      color: #94a3b8;
      cursor: pointer;
      font-size: 1rem;
      padding: 4px;
    }
    .gp-chat-close:hover {
      color: #ffffff;
    }
    .gp-chat-body {
      flex: 1;
      min-height: 0;
      overflow-y: auto;
      padding: 14px;
      background: #f8fafc;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .gp-chat-loading {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 8px;
      font-size: 0.8125rem;
      color: var(--gp-muted);
      padding: 8px;
    }
    .gp-bubble-row {
      display: flex;
    }
    .row-user { justify-content: flex-end; }
    .row-bot { justify-content: flex-start; }
    .gp-bubble {
      max-width: 85%;
      padding: 10px 13px;
      border-radius: 12px;
      font-size: 0.875rem;
      line-height: 1.48;
      border: 1px solid var(--gp-border);
      background: #ffffff;
      color: var(--gp-text);
    }
    .row-user .gp-bubble {
      background: var(--gp-primary);
      border-color: var(--gp-primary);
      color: #ffffff;
    }
    .bubble-error {
      background: var(--gp-danger-bg);
      border-color: var(--gp-danger-border);
      color: var(--gp-danger-text);
    }
    .gp-bubble-time {
      font-size: 0.6875rem;
      opacity: 0.7;
      margin-top: 4px;
      text-align: right;
    }
    .gp-suggestions {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-top: 10px;
    }
    .gp-suggestion-btn {
      font-size: 0.75rem;
      padding: 5px 10px;
      border-radius: 999px;
      border: 1px solid var(--gp-primary-border);
      background: var(--gp-primary-soft);
      color: var(--gp-primary-dark);
      cursor: pointer;
      font-weight: 500;
      text-align: left;
    }
    .gp-suggestion-btn:hover {
      background: #dbeafe;
    }
    .gp-chat-footer {
      padding: 10px 12px;
      background: #ffffff;
      border-top: 1px solid var(--gp-border);
      display: flex;
      gap: 8px;
      align-items: center;
    }
    .gp-typing-dots {
      display: inline-flex;
      gap: 4px;
      padding: 4px 2px;
    }
    .gp-typing-dots span {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: #94a3b8;
      animation: gpBounce 1.2s infinite ease-in-out;
    }
    .gp-typing-dots span:nth-child(2) { animation-delay: 0.2s; }
    .gp-typing-dots span:nth-child(3) { animation-delay: 0.4s; }
    @keyframes gpBounce {
      0%, 80%, 100% { transform: scale(0.7); opacity: 0.5; }
      40% { transform: scale(1); opacity: 1; }
    }
    @media (max-width: 768px) {
      .gp-chat-launcher {
        bottom: 76px;
        right: 16px;
      }
      .gp-chat-window {
        bottom: 130px;
        right: 12px;
      }
    }
  `]
})
export class ChatbotWidgetComponent implements OnDestroy {
  readonly chatbot = inject(AiChatbotService);
  private readonly platformId = inject(PLATFORM_ID);

  @ViewChild('scrollContainer') private scrollContainer?: ElementRef<HTMLDivElement>;

  isOpen = signal(false);
  inputText = '';
  private scrollTimers: Array<ReturnType<typeof setTimeout>> = [];

  constructor() {
    effect(() => {
      const open = this.isOpen();
      this.chatbot.messages();
      this.chatbot.isTyping();
      this.chatbot.isLoadingHistory();
      this.chatbot.scrollTrigger();
      if (open) {
        this.scheduleScrollToBottom();
      }
    });
  }

  ngOnDestroy(): void {
    this.clearScrollTimers();
  }

  toggleChat(): void {
    const next = !this.isOpen();
    this.isOpen.set(next);
    if (next) {
      this.chatbot.loadHistory();
      this.scheduleScrollToBottom();
    }
  }

  sendCurrentMessage(): void {
    if (!this.inputText.trim()) return;
    this.chatbot.sendMessage(this.inputText);
    this.inputText = '';
  }

  sendSuggestion(sug: string): void {
    this.chatbot.sendMessage(sug);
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
    const el = this.scrollContainer?.nativeElement;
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
