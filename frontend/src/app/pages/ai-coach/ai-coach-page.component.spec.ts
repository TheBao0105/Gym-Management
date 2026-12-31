import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { ChatbotWidgetComponent } from '../../shared/components/chatbot/chatbot-widget.component';
import { AiCoachPageComponent } from './ai-coach-page.component';

describe('AiCoachPageComponent', () => {
  it('cancels late history and replies on account switches and permits a failed history request to retry', () => {
    const currentUser = signal({ id: 'member-1' });
    TestBed.configureTestingModule({
      imports: [AiCoachPageComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { currentUser } }]
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AiCoachPageComponent);
    fixture.detectChanges();
    const chat = fixture.componentInstance.chatbot;
    const history = () => http.expectOne(req => req.url.endsWith('/ai-coach/history'));
    const first = history();
    currentUser.set({ id: 'member-2' });
    fixture.detectChanges();
    expect(first.cancelled).toBe(true);
    expect(chat.isLoadingHistory()).toBe(false);
    chat.loadHistory();
    history().flush({}, { status: 503, statusText: 'Unavailable' });
    expect(chat.historyLoaded()).toBe(false);
    chat.loadHistory();
    history().flush({ data: { content: [] } });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Cách đăng ký gói tập?');
    expect(fixture.nativeElement.textContent).toContain('Dùng thẻ QR check-in như thế nào?');
    chat.sendMessage('Thông tin riêng của tôi');
    const pending = http.expectOne(req => req.url.endsWith('/ai-coach/chat'));
    expect(pending.request.body).toEqual({ message: 'Thông tin riêng của tôi' });
    currentUser.set({ id: 'member-3' });
    fixture.detectChanges();
    expect(pending.cancelled).toBe(true);
    expect(chat.isTyping()).toBe(false);
    expect(chat.messages().map(message => message.id)).toEqual(['welcome-0']);
    expect(chat.historyLoaded()).toBe(false);
    http.verify();
  });

  it('preserves drafts in the page and widget during history loading and in-flight sends', () => {
    TestBed.configureTestingModule({
      imports: [AiCoachPageComponent, ChatbotWidgetComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AiCoachPageComponent);
    const page = fixture.componentInstance;
    const widget = TestBed.createComponent(ChatbotWidgetComponent).componentInstance;
    fixture.detectChanges();
    page.promptText = 'Giờ mở cửa?';
    widget.inputText = 'Câu tiếp theo';
    page.onSend();
    expect(page.promptText).toBe('Giờ mở cửa?');
    http.expectNone(req => req.url.endsWith('/ai-coach/chat'));
    http.expectOne(req => req.url.endsWith('/ai-coach/history')).flush({ data: { content: [] } });
    page.onSend();
    expect(page.promptText).toBe('');
    widget.sendCurrentMessage();
    expect(widget.inputText).toBe('Câu tiếp theo');
    page.chatbot.clearHistory();
    http.expectNone(req => req.method === 'DELETE');
    http.expectOne(req => req.url.endsWith('/ai-coach/chat')).flush({ data: {
      userMessage: { id: 1, sender: 'USER', content: 'Giờ mở cửa?', createdAt: '2026-12-02T09:00:00' },
      aiMessage: { id: 2, sender: 'AI', content: '06:00', createdAt: '2026-12-02T09:00:01' }
    } });
    expect(widget.chatbot.messages().at(-1)?.text).toBe('06:00');
    page.chatbot.clearHistory();
    http.expectOne(req => req.method === 'DELETE').flush({}, { status: 503, statusText: 'Unavailable' });
    expect(page.chatbot.busy()).toBe(false);
    expect(page.chatbot.messages().at(-1)?.text).toBe('06:00');
    http.verify();
  });

  it('renders Gemini bullets and emphasis consistently without rendering HTML supplied by either sender', () => {
    TestBed.configureTestingModule({
      imports: [AiCoachPageComponent, ChatbotWidgetComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]
    });
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(AiCoachPageComponent);
    const widget = TestBed.createComponent(ChatbotWidgetComponent);
    page.detectChanges();
    widget.componentInstance.isOpen.set(true);
    http.expectOne(req => req.url.endsWith('/ai-coach/history')).flush({ data: { content: [
      { id: 1, sender: 'USER', content: '**dữ liệu** <b>của tôi</b>', createdAt: '2026-12-02T08:00:00' },
      { id: 2, sender: 'AI', content: '*   **Buổi 1** Thân trên\n- **Buổi 2** <i>Thân dưới</i>', createdAt: '2026-12-02T08:00:01' }
    ] } });
    for (const fixture of [page, widget]) {
      fixture.detectChanges();
      const view: HTMLElement = fixture.nativeElement;
      const messages = view.querySelectorAll('.gp-msg-text,.gp-bubble-text');
      expect(messages[0].textContent).toBe('**dữ liệu** <b>của tôi</b>');
      expect(messages[1].querySelectorAll('strong')).toHaveLength(2);
      expect(messages[1].textContent).toBe('• Buổi 1 Thân trên• Buổi 2 <i>Thân dưới</i>');
      expect(messages[1].querySelector('br')).not.toBeNull();
      expect(view.querySelector('.gp-msg-text b,.gp-bubble-text b,.gp-msg-text i,.gp-bubble-text i')).toBeNull();
    }
    http.verify();
  });

  it('renders references for answers and history while supporting older messages', () => {
    TestBed.configureTestingModule({
      imports: [AiCoachPageComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AiCoachPageComponent);
    const view: HTMLElement = fixture.nativeElement;
    const userMessage = { id: 1, sender: 'USER', content: 'Lịch sử tập?', createdAt: '2026-12-02T08:00:00' };
    const aiMessage = { id: 2, sender: 'AI', content: 'Hai buổi', createdAt: '2026-12-02T08:00:01',
      sources: ['Lịch sử tập của bạn'] };
    fixture.detectChanges();
    http.expectOne(req => req.url.endsWith('/ai-coach/history')).flush({ data: { content: [userMessage] } });
    fixture.detectChanges();
    expect(view.querySelector('details')).toBeNull();

    fixture.componentInstance.chatbot.sendMessage(userMessage.content);
    http.expectOne(req => req.url.endsWith('/ai-coach/chat')).flush({ data: { userMessage, aiMessage } });
    fixture.detectChanges();
    expect(view.querySelector('details li')?.textContent).toBe(aiMessage.sources[0]);

    fixture.componentInstance.chatbot.loadHistory(true);
    http.expectOne(req => req.url.endsWith('/ai-coach/history')).flush({ data: { content: [userMessage, aiMessage] } });
    fixture.detectChanges();
    expect(view.querySelectorAll('details')).toHaveLength(1);
    expect(view.querySelector('details li')?.textContent).toBe(aiMessage.sources[0]);
    http.verify();
  });
});
