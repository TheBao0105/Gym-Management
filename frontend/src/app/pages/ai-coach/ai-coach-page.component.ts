import { Component, inject, signal, ViewChild, ElementRef, AfterViewChecked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AiChatbotService } from '../../core/services/ai-chatbot.service';

@Component({
  selector: 'app-ai-coach-page',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="ai-coach-page">
      <div class="page-header">
        <div class="header-text">
          <h2>Trợ Lý AI Thể Hình & Tư Vấn Hội Viên (Apex AI Coach)</h2>
          <p class="subtitle">Tư vấn lịch tập gym, tính toán calo dinh dưỡng cá nhân hóa và giải đáp chính sách dịch vụ 24/7</p>
        </div>
        <div class="bot-badge">
          <span class="bot-dot"></span>
          <span>APEX AI ENGINE v2.6 • GPT-4 FITNESS TUNED</span>
        </div>
      </div>

      <!-- 2-COL LAYOUT: CHAT CONSOLE & QUICK ADVICE SIDEBAR -->
      <div class="ai-layout">
        <!-- LEFT: INTERACTIVE CHAT CONSOLE -->
        <div class="chat-console">
          <!-- Chat messages area -->
          <div class="messages-area" #chatContainer>
            <div 
              *ngFor="let msg of chatbot.messages()" 
              class="msg-row"
              [ngClass]="msg.sender === 'user' ? 'row-user' : 'row-bot'"
            >
              <div class="msg-avatar" *ngIf="msg.sender === 'bot'">AI</div>
              <div class="msg-card">
                <div class="msg-text" [innerHTML]="formatMessage(msg.text)"></div>
                <div class="msg-time">{{ msg.timestamp }}</div>

                <!-- Quick Action Buttons -->
                <div class="msg-actions" *ngIf="msg.quickActions && msg.quickActions.length > 0">
                  <button 
                    *ngFor="let act of msg.quickActions" 
                    class="btn-act"
                    (click)="handleAction(act)"
                  >
                    {{ act.label }} →
                  </button>
                </div>

                <!-- Suggestions -->
                <div class="msg-suggestions" *ngIf="msg.suggestions && msg.suggestions.length > 0">
                  <button 
                    *ngFor="let sug of msg.suggestions" 
                    class="btn-sug"
                    (click)="sendSuggestion(sug)"
                  >
                    {{ sug }}
                  </button>
                </div>
              </div>
            </div>

            <!-- Typing indicator -->
            <div class="msg-row row-bot" *ngIf="chatbot.isTyping()">
              <div class="msg-avatar">AI</div>
              <div class="msg-card">
                <div class="typing-dots">
                  <span></span>
                  <span></span>
                  <span></span>
                </div>
              </div>
            </div>
          </div>

          <!-- Bottom Prompt Input -->
          <div class="chat-input-bar">
            <form (ngSubmit)="sendCurrentMessage()" class="input-form">
              <input 
                type="text" 
                [(ngModel)]="userInput" 
                name="chatText"
                placeholder="Hỏi Apex AI về lịch tập, calo, dinh dưỡng, gói tập hoặc cách đặt lịch PT..." 
                autocomplete="off"
              />
              <button type="submit" [disabled]="!userInput.trim()" class="btn btn-primary">
                Gửi câu hỏi ➔
              </button>
            </form>
          </div>
        </div>

        <!-- RIGHT: FITNESS TOOLKIT & TOPICS -->
        <div class="toolkit-sidebar">
          <!-- QUICK TOPIC PROMPTS -->
          <div class="panel">
            <h4>Chủ Đề Tư Vấn Phổ Biến</h4>
            <div class="topics-list">
              <button class="topic-btn" (click)="sendSuggestion('Lịch tập tăng cơ 4 ngày/tuần')">
                <span class="topic-icon">🏋️</span>
                <div>
                  <strong>Lịch tập tăng cơ 4 ngày</strong>
                  <small>Phân bổ Upper / Lower tối ưu</small>
                </div>
              </button>

              <button class="topic-btn" (click)="sendSuggestion('Cách tính Calo để giảm mỡ')">
                <span class="topic-icon">🥗</span>
                <div>
                  <strong>Tính Calo giảm mỡ khoa học</strong>
                  <small>Công thức TDEE, Deficit & Macro</small>
                </div>
              </button>

              <button class="topic-btn" (click)="sendSuggestion('Gói tập nào tối ưu nhất?')">
                <span class="topic-icon">🏆</span>
                <div>
                  <strong>Tư vấn chọn gói tập</strong>
                  <small>Quyền lợi gói VIP Gold & Diamond</small>
                </div>
              </button>

              <button class="topic-btn" (click)="sendSuggestion('Hướng dẫn đặt lịch PT 1-1')">
                <span class="topic-icon">📅</span>
                <div>
                  <strong>Đặt lịch Huấn luyện viên PT</strong>
                  <small>Quy trình đặt và dời lịch</small>
                </div>
              </button>

              <button class="topic-btn" (click)="sendSuggestion('Giờ mở cửa và quy định sàn tập')">
                <span class="topic-icon">🕒</span>
                <div>
                  <strong>Giờ mở cửa & Tiện ích Sauna</strong>
                  <small>Thời gian mở cửa, khăn tập, nước</small>
                </div>
              </button>
            </div>
          </div>

          <!-- QUICK BMI & WATER CALCULATOR WIDGET -->
          <div class="panel widget-panel">
            <h4>Công Cụ Tính Nhanh Chỉ Số Thể Hình</h4>

            <div class="calc-row">
              <div class="c-group">
                <label>Chiều cao (cm):</label>
                <input type="number" [(ngModel)]="calcHeight" (input)="computeBmi()" class="form-control" />
              </div>
              <div class="c-group">
                <label>Cân nặng (kg):</label>
                <input type="number" [(ngModel)]="calcWeight" (input)="computeBmi()" class="form-control" />
              </div>
            </div>

            <div class="bmi-result-card">
              <div class="bmi-num font-mono text-primary">{{ computedBmi() }}</div>
              <div>
                <strong>{{ bmiCategory() }}</strong>
                <p>Khuyến nghị nạp tối thiểu: <strong class="text-cyan">{{ (calcWeight * 2.2).toFixed(0) }}g Protein/ngày</strong></p>
                <p>Nước uống mỗi ngày: <strong class="text-amber">{{ (calcWeight * 0.04).toFixed(1) }} Lít</strong></p>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .ai-coach-page {
      display: flex;
      flex-direction: column;
      gap: 20px;
    }
    .page-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 16px;
    }
    .header-text h2 { font-size: 1.5rem; }
    .subtitle { font-size: 0.85rem; color: #94a3b8; }
    .bot-badge {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 6px 14px;
      background: rgba(168, 85, 247, 0.12);
      border: 1px solid rgba(168, 85, 247, 0.3);
      border-radius: 9999px;
      color: #a855f7;
      font-size: 0.72rem;
      font-weight: 800;
    }
    .bot-dot {
      width: 8px;
      height: 8px;
      background: #a855f7;
      border-radius: 50%;
      animation: blink 1.5s infinite;
    }

    .ai-layout {
      display: grid;
      grid-template-columns: 1.6fr 1fr;
      gap: 20px;
      height: calc(100vh - 180px);
      min-height: 550px;
    }
    @media (max-width: 1024px) {
      .ai-layout {
        grid-template-columns: 1fr;
        height: auto;
      }
    }

    /* Chat console */
    .chat-console {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 18px;
      display: flex;
      flex-direction: column;
      overflow: hidden;
    }
    .messages-area {
      flex: 1;
      overflow-y: auto;
      padding: 24px;
      display: flex;
      flex-direction: column;
      gap: 20px;
      background: #060e20;
    }

    .msg-row {
      display: flex;
      gap: 12px;
      max-width: 85%;
    }
    .row-bot { align-self: flex-start; }
    .row-user {
      align-self: flex-end;
      flex-direction: row-reverse;
    }
    .msg-avatar {
      width: 34px;
      height: 34px;
      border-radius: 10px;
      background: linear-gradient(135deg, #16a34a, #22c55e);
      color: #060e20;
      font-weight: 800;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 0.8rem;
      flex-shrink: 0;
    }

    .msg-card {
      display: flex;
      flex-direction: column;
      gap: 6px;
    }
    .msg-text {
      padding: 14px 18px;
      border-radius: 16px;
      font-size: 0.88rem;
      line-height: 1.5;
      white-space: pre-line;
      word-break: break-word;
    }
    .row-bot .msg-text {
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-top-left-radius: 4px;
      color: #f1f5f9;
    }
    .row-user .msg-text {
      background: #22c55e;
      color: #060e20;
      font-weight: 500;
      border-top-right-radius: 4px;
    }
    .msg-time {
      font-size: 0.68rem;
      color: #64748b;
    }
    .row-user .msg-time { text-align: right; }

    .msg-actions {
      display: flex;
      flex-direction: column;
      gap: 6px;
      margin-top: 6px;
    }
    .btn-act {
      background: rgba(34, 197, 94, 0.15);
      border: 1px solid rgba(34, 197, 94, 0.3);
      color: #22c55e;
      padding: 8px 14px;
      border-radius: 8px;
      font-size: 0.82rem;
      font-weight: 600;
      cursor: pointer;
      text-align: left;
      transition: all 0.2s;
    }
    .btn-act:hover {
      background: #22c55e;
      color: #060e20;
    }

    .msg-suggestions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 8px;
    }
    .btn-sug {
      background: #1c263d;
      border: 1px solid rgba(255, 255, 255, 0.1);
      color: #94a3b8;
      padding: 6px 12px;
      border-radius: 9999px;
      font-size: 0.75rem;
      cursor: pointer;
      transition: all 0.2s;
    }
    .btn-sug:hover {
      border-color: #22c55e;
      color: #22c55e;
      background: rgba(34, 197, 94, 0.1);
    }

    .typing-dots {
      display: flex;
      gap: 4px;
      padding: 12px 16px;
      background: #131b2e;
      border-radius: 14px;
      width: fit-content;
    }
    .typing-dots span {
      width: 8px;
      height: 8px;
      background: #22c55e;
      border-radius: 50%;
      animation: bounce 1.2s infinite;
    }
    .typing-dots span:nth-child(2) { animation-delay: 0.2s; }
    .typing-dots span:nth-child(3) { animation-delay: 0.4s; }

    .chat-input-bar {
      padding: 16px 20px;
      background: #131b2e;
      border-top: 1px solid rgba(255, 255, 255, 0.08);
    }
    .input-form {
      display: flex;
      gap: 12px;
    }
    .input-form input {
      flex: 1;
      background: #060e20;
      border: 1px solid rgba(255, 255, 255, 0.1);
      border-radius: 12px;
      padding: 12px 18px;
      color: #fff;
      font-size: 0.9rem;
      outline: none;
    }
    .input-form input:focus {
      border-color: #22c55e;
    }

    /* Toolkit sidebar */
    .toolkit-sidebar {
      display: flex;
      flex-direction: column;
      gap: 18px;
      overflow-y: auto;
    }
    .toolkit-sidebar h4 { font-size: 0.95rem; margin-bottom: 14px; }

    .topics-list {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .topic-btn {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 10px 14px;
      background: #131b2e;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 10px;
      color: #f1f5f9;
      cursor: pointer;
      text-align: left;
      transition: all 0.2s;
    }
    .topic-btn:hover {
      border-color: #22c55e;
      background: rgba(34, 197, 94, 0.08);
      transform: translateX(3px);
    }
    .topic-icon { font-size: 1.25rem; }
    .topic-btn strong { display: block; font-size: 0.85rem; }
    .topic-btn small { font-size: 0.72rem; color: #94a3b8; }

    /* Calculator */
    .calc-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
      margin-bottom: 12px;
    }
    .c-group label {
      display: block;
      font-size: 0.72rem;
      color: #94a3b8;
      margin-bottom: 4px;
    }
    .bmi-result-card {
      background: #131b2e;
      border-radius: 10px;
      padding: 12px 16px;
      display: flex;
      align-items: center;
      gap: 16px;
    }
    .bmi-num { font-size: 2rem; font-weight: 800; }
    .bmi-result-card strong { display: block; font-size: 0.88rem; margin-bottom: 2px; }
    .bmi-result-card p { font-size: 0.75rem; color: #94a3b8; }
  `]
})
export class AiCoachPageComponent implements AfterViewChecked {
  chatbot = inject(AiChatbotService);
  router = inject(Router);

  @ViewChild('chatContainer') private chatContainer!: ElementRef;

  userInput = '';
  calcHeight = 175;
  calcWeight = 72;

  computedBmi = signal<number>(23.5);
  bmiCategory = signal<string>('Thể Trạng Cân Đối (Normal Fit)');

  computeBmi() {
    if (this.calcHeight > 0 && this.calcWeight > 0) {
      const val = Number((this.calcWeight / Math.pow(this.calcHeight / 100, 2)).toFixed(1));
      this.computedBmi.set(val);

      if (val < 18.5) {
        this.bmiCategory.set('Hơi gầy (Underweight - Cần tăng cơ)');
      } else if (val < 24.9) {
        this.bmiCategory.set('Cân đối lý tưởng (Normal Athletic)');
      } else {
        this.bmiCategory.set('Thừa cân (Overweight - Cần thâm hụt calo)');
      }
    }
  }

  sendCurrentMessage() {
    if (!this.userInput.trim()) return;
    this.chatbot.sendMessage(this.userInput);
    this.userInput = '';
  }

  sendSuggestion(sug: string) {
    this.chatbot.sendMessage(sug);
  }

  handleAction(action: { label: string; action: string; payload?: any }) {
    if (action.action === 'NAVIGATE' && action.payload) {
      this.router.navigate([action.payload]);
    }
  }

  formatMessage(text: string): string {
    return text
      .replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>')
      .replace(/\*(.*?)\*/g, '<em>$1</em>');
  }

  ngAfterViewChecked() {
    this.scrollToBottom();
  }

  private scrollToBottom() {
    try {
      if (this.chatContainer) {
        this.chatContainer.nativeElement.scrollTop = this.chatContainer.nativeElement.scrollHeight;
      }
    } catch {}
  }
}
