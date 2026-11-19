import { Component, inject, signal, ViewChild, ElementRef, AfterViewChecked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AiChatbotService } from '../../../core/services/ai-chatbot.service';

@Component({
  selector: 'app-chatbot-widget',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <!-- Floating Launcher Button -->
    <button class="chat-launcher" (click)="toggleChat()" [class.active]="isOpen()" title="Trợ lý Apex AI">
      <div class="launcher-icon">
        <span *ngIf="!isOpen()">🤖</span>
        <span *ngIf="isOpen()">✕</span>
      </div>
      <span class="launcher-label" *ngIf="!isOpen()">Apex AI Coach</span>
      <span class="pulse-dot"></span>
    </button>

    <!-- Chat Window Popup -->
    <div class="chat-window" *ngIf="isOpen()">
      <!-- Chat Header -->
      <div class="chat-header">
        <div class="chat-bot-avatar">
          <span>🤖</span>
          <span class="online-indicator"></span>
        </div>
        <div class="chat-bot-meta">
          <div class="chat-bot-name">Apex AI Coach</div>
          <div class="chat-bot-status">Trợ lý thể hình 24/7 • Luôn sẵn sàng</div>
        </div>
        <button class="btn-close-chat" (click)="toggleChat()" aria-label="Đóng chat">✕</button>
      </div>

      <!-- Messages Body -->
      <div class="chat-body" #scrollContainer>
        <div 
          *ngFor="let msg of chatbot.messages()" 
          class="chat-bubble-row"
          [ngClass]="msg.sender === 'user' ? 'row-user' : 'row-bot'"
        >
          <div class="bubble-avatar" *ngIf="msg.sender === 'bot'">AI</div>
          <div class="bubble-content">
            <div class="bubble-text" [innerHTML]="formatMessage(msg.text)"></div>
            <div class="bubble-time">{{ msg.timestamp }}</div>

            <!-- Quick Action Links -->
            <div class="bubble-actions" *ngIf="msg.quickActions && msg.quickActions.length > 0">
              <button 
                *ngFor="let act of msg.quickActions" 
                class="btn-quick-act"
                (click)="handleAction(act)"
              >
                {{ act.label }} →
              </button>
            </div>

            <!-- Suggestion Pills -->
            <div class="bubble-suggestions" *ngIf="msg.suggestions && msg.suggestions.length > 0">
              <button 
                *ngFor="let sug of msg.suggestions" 
                class="btn-suggestion"
                (click)="sendSuggestion(sug)"
              >
                {{ sug }}
              </button>
            </div>
          </div>
        </div>

        <!-- Typing Indicator -->
        <div class="chat-bubble-row row-bot" *ngIf="chatbot.isTyping()">
          <div class="bubble-avatar">AI</div>
          <div class="bubble-content">
            <div class="typing-indicator">
              <span></span>
              <span></span>
              <span></span>
            </div>
          </div>
        </div>
      </div>

      <!-- Chat Input Footer -->
      <div class="chat-footer">
        <form (ngSubmit)="sendCurrentMessage()" class="chat-input-form">
          <input 
            type="text" 
            [(ngModel)]="inputText" 
            name="chatInput"
            placeholder="Hỏi AI về lịch tập, calo, gói tập..." 
            autocomplete="off"
          />
          <button type="submit" [disabled]="!inputText.trim()" class="btn-send" aria-label="Gửi tin nhắn">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5">
              <line x1="22" y1="2" x2="11" y2="13"></line>
              <polygon points="22 2 15 22 11 13 2 9 22 2"></polygon>
            </svg>
          </button>
        </form>
      </div>
    </div>
  `,
  styles: [`
    .chat-launcher {
      position: fixed;
      bottom: 28px;
      right: 28px;
      z-index: 999;
      display: flex;
      align-items: center;
      gap: 10px;
      background: linear-gradient(135deg, #16a34a 0%, #22c55e 100%);
      color: #060e20;
      border: none;
      padding: 10px 18px 10px 14px;
      border-radius: 9999px;
      cursor: pointer;
      box-shadow: 0 10px 25px rgba(34, 197, 94, 0.4);
      font-weight: 700;
      font-size: 0.9rem;
      transition: all 0.25s cubic-bezier(0.16, 1, 0.3, 1);
    }
    .chat-launcher:hover {
      transform: translateY(-3px) scale(1.02);
      box-shadow: 0 14px 30px rgba(34, 197, 94, 0.5);
    }
    .launcher-icon {
      font-size: 1.25rem;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .pulse-dot {
      width: 8px;
      height: 8px;
      background: #060e20;
      border-radius: 50%;
      animation: pulse 1.5s infinite;
    }
    @keyframes pulse {
      0% { transform: scale(0.9); opacity: 0.8; }
      50% { transform: scale(1.3); opacity: 1; }
      100% { transform: scale(0.9); opacity: 0.8; }
    }

    .chat-window {
      position: fixed;
      bottom: 90px;
      right: 28px;
      width: 390px;
      max-width: calc(100vw - 40px);
      height: 580px;
      max-height: calc(100vh - 120px);
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.12);
      border-radius: 20px;
      display: flex;
      flex-direction: column;
      box-shadow: 0 20px 50px rgba(0, 0, 0, 0.7);
      z-index: 998;
      overflow: hidden;
      animation: scaleUp 0.25s cubic-bezier(0.16, 1, 0.3, 1);
    }

    .chat-header {
      padding: 16px;
      background: #131b2e;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);
      display: flex;
      align-items: center;
      gap: 12px;
    }
    .chat-bot-avatar {
      position: relative;
      width: 40px;
      height: 40px;
      border-radius: 12px;
      background: rgba(34, 197, 94, 0.15);
      border: 1px solid rgba(34, 197, 94, 0.3);
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 1.3rem;
    }
    .online-indicator {
      position: absolute;
      bottom: -2px;
      right: -2px;
      width: 10px;
      height: 10px;
      background: #22c55e;
      border-radius: 50%;
      border: 2px solid #0b1326;
    }
    .chat-bot-meta {
      flex: 1;
    }
    .chat-bot-name {
      font-weight: 700;
      font-size: 0.95rem;
      color: #f1f5f9;
    }
    .chat-bot-status {
      font-size: 0.72rem;
      color: #22c55e;
    }
    .btn-close-chat {
      background: transparent;
      border: none;
      color: #94a3b8;
      font-size: 1.1rem;
      cursor: pointer;
      padding: 4px;
    }
    .btn-close-chat:hover {
      color: #fff;
    }

    .chat-body {
      flex: 1;
      padding: 16px;
      overflow-y: auto;
      display: flex;
      flex-direction: column;
      gap: 16px;
      background: #060e20;
    }
    .chat-bubble-row {
      display: flex;
      gap: 10px;
      max-width: 90%;
    }
    .row-bot {
      align-self: flex-start;
    }
    .row-user {
      align-self: flex-end;
      flex-direction: row-reverse;
    }
    .bubble-avatar {
      width: 28px;
      height: 28px;
      border-radius: 8px;
      background: #22c55e;
      color: #060e20;
      font-size: 0.65rem;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }
    .bubble-content {
      display: flex;
      flex-direction: column;
      gap: 6px;
    }
    .bubble-text {
      padding: 12px 14px;
      border-radius: 14px;
      font-size: 0.85rem;
      line-height: 1.45;
      white-space: pre-line;
      word-break: break-word;
    }
    .row-bot .bubble-text {
      background: #131b2e;
      color: #f1f5f9;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-top-left-radius: 4px;
    }
    .row-user .bubble-text {
      background: #22c55e;
      color: #060e20;
      font-weight: 500;
      border-top-right-radius: 4px;
    }
    .bubble-time {
      font-size: 0.65rem;
      color: #64748b;
      align-self: flex-end;
    }
    .row-bot .bubble-time {
      align-self: flex-start;
    }

    .bubble-actions {
      display: flex;
      flex-direction: column;
      gap: 6px;
      margin-top: 4px;
    }
    .btn-quick-act {
      background: rgba(34, 197, 94, 0.15);
      border: 1px solid rgba(34, 197, 94, 0.3);
      color: #22c55e;
      padding: 6px 12px;
      border-radius: 8px;
      font-size: 0.78rem;
      font-weight: 600;
      cursor: pointer;
      text-align: left;
      transition: all 0.2s;
    }
    .btn-quick-act:hover {
      background: #22c55e;
      color: #060e20;
    }

    .bubble-suggestions {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-top: 6px;
    }
    .btn-suggestion {
      background: #1c263d;
      border: 1px solid rgba(255, 255, 255, 0.1);
      color: #94a3b8;
      padding: 5px 10px;
      border-radius: 9999px;
      font-size: 0.72rem;
      cursor: pointer;
      transition: all 0.2s;
    }
    .btn-suggestion:hover {
      border-color: #22c55e;
      color: #22c55e;
      background: rgba(34, 197, 94, 0.08);
    }

    .typing-indicator {
      display: flex;
      align-items: center;
      gap: 4px;
      padding: 10px 14px;
      background: #131b2e;
      border-radius: 12px;
      width: fit-content;
    }
    .typing-indicator span {
      width: 6px;
      height: 6px;
      background: #22c55e;
      border-radius: 50%;
      animation: bounce 1.2s infinite;
    }
    .typing-indicator span:nth-child(2) { animation-delay: 0.2s; }
    .typing-indicator span:nth-child(3) { animation-delay: 0.4s; }

    @keyframes bounce {
      0%, 80%, 100% { transform: translateY(0); }
      40% { transform: translateY(-5px); }
    }

    .chat-footer {
      padding: 12px;
      background: #131b2e;
      border-top: 1px solid rgba(255, 255, 255, 0.08);
    }
    .chat-input-form {
      display: flex;
      gap: 8px;
    }
    .chat-input-form input {
      flex: 1;
      background: #060e20;
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 12px;
      padding: 10px 14px;
      color: #f1f5f9;
      font-size: 0.85rem;
      outline: none;
      transition: border-color 0.2s;
    }
    .chat-input-form input:focus {
      border-color: #22c55e;
    }
    .btn-send {
      width: 40px;
      height: 40px;
      border-radius: 10px;
      background: #22c55e;
      color: #060e20;
      border: none;
      display: flex;
      align-items: center;
      justify-content: center;
      cursor: pointer;
      transition: all 0.2s;
      flex-shrink: 0;
    }
    .btn-send:disabled {
      background: #1c263d;
      color: #64748b;
      cursor: not-allowed;
    }
    .btn-send svg {
      width: 18px;
      height: 18px;
    }
  `]
})
export class ChatbotWidgetComponent implements AfterViewChecked {
  chatbot = inject(AiChatbotService);
  router = inject(Router);

  @ViewChild('scrollContainer') private scrollContainer!: ElementRef;

  isOpen = signal(false);
  inputText = '';

  toggleChat() {
    this.isOpen.update(v => !v);
  }

  sendCurrentMessage() {
    if (!this.inputText.trim()) return;
    this.chatbot.sendMessage(this.inputText);
    this.inputText = '';
  }

  sendSuggestion(suggestion: string) {
    this.chatbot.sendMessage(suggestion);
  }

  handleAction(action: { label: string; action: string; payload?: any }) {
    if (action.action === 'NAVIGATE' && action.payload) {
      this.router.navigate([action.payload]);
      this.isOpen.set(false);
    }
  }

  formatMessage(text: string): string {
    // Basic bold markdown renderer
    return text
      .replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>')
      .replace(/\*(.*?)\*/g, '<em>$1</em>');
  }

  ngAfterViewChecked() {
    this.scrollToBottom();
  }

  private scrollToBottom() {
    try {
      if (this.scrollContainer) {
        this.scrollContainer.nativeElement.scrollTop = this.scrollContainer.nativeElement.scrollHeight;
      }
    } catch {}
  }
}
