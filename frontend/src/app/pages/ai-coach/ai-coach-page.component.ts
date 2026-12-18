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
  templateUrl: './ai-coach-page.component.html',
  styleUrl: './ai-coach-page.component.scss'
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
