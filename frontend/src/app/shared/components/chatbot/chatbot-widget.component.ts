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
  templateUrl: './chatbot-widget.component.html',
  styleUrl: './chatbot-widget.component.scss'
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
