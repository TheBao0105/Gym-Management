import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { WorkoutClass } from '../../../core/models/gym.model';

@Component({
  selector: 'app-schedule-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="schedule-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Lịch Tập & Lớp Học Tuần</h2>
          <p class="subtitle">Thời khóa biểu các lớp Group-X (Yoga, HIIT, Boxing, BodyPump, Spinning)</p>
        </div>
        <button class="btn btn-primary" (click)="openAddModal()">
          + Xếp Ca Lớp Mới
        </button>
      </div>

      <!-- DAYS OF WEEK TABS -->
      <div class="day-tabs">
        <button 
          *ngFor="let day of days" 
          [class.active]="selectedDay() === day"
          (click)="selectedDay.set(day)"
        >
          {{ day }}
        </button>
      </div>

      <!-- CLASSES LIST FOR SELECTED DAY -->
      <div class="classes-grid">
        <div *ngFor="let c of classesForDay()" class="class-card">
          <div class="class-card-header">
            <span class="category-tag">{{ c.category }}</span>
            <span 
              class="intensity-badge"
              [ngClass]="'intensity-' + c.intensity.toLowerCase()"
            >
              {{ c.intensity }}
            </span>
          </div>

          <h3 class="class-title">{{ c.title }}</h3>
          <p class="class-desc">{{ c.description }}</p>

          <div class="class-details">
            <div class="cd-row">
              <span class="icon">⏰</span>
              <strong class="font-mono text-primary">{{ c.startTime }} - {{ c.endTime }}</strong>
            </div>
            <div class="cd-row">
              <span class="icon">📍</span>
              <span>Phòng: <strong>{{ c.roomName }}</strong></span>
            </div>
            <div class="cd-row">
              <span class="icon">🏋️</span>
              <span>HLV đứng lớp: <strong class="text-cyan">{{ c.trainerName }}</strong></span>
            </div>
            <div class="cd-row">
              <span class="icon">👥</span>
              <span>Sĩ số: <strong>{{ c.currentParticipants }}/{{ c.maxParticipants }}</strong> học viên</span>
            </div>
          </div>

          <!-- Capacity Bar -->
          <div class="cap-bar-wrapper">
            <div 
              class="cap-fill" 
              [style.width.%]="(c.currentParticipants / c.maxParticipants) * 100"
              [class.full]="c.currentParticipants >= c.maxParticipants"
            ></div>
          </div>

          <div class="class-card-footer">
            <span class="status-pill" [class.full]="c.currentParticipants >= c.maxParticipants">
              {{ c.currentParticipants >= c.maxParticipants ? 'ĐÃ ĐẦY CHỖ' : 'CÒN CHỖ ĐĂNG KÝ' }}
            </span>
            <button class="btn-icon text-red" (click)="deleteClass(c.id)" title="Hủy lớp">🗑️</button>
          </div>
        </div>

        <div *ngIf="classesForDay().length === 0" class="no-classes">
          <p>Chưa có lớp học nào được xếp vào ngày <strong>{{ selectedDay() }}</strong>.</p>
          <button class="btn btn-outline btn-sm" (click)="openAddModal()">+ Thêm ca lớp ngay</button>
        </div>
      </div>

      <!-- MODAL: ADD CLASS -->
      <div class="modal-backdrop" *ngIf="showAddModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Thêm Ca Lớp Học Mới</h3>
            <button class="btn-icon" (click)="showAddModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="saveNewClass()">
              <div class="form-group">
                <label class="form-label">Tên lớp học *</label>
                <input type="text" class="form-control" [(ngModel)]="newClassForm.title" name="title" required placeholder="ví dụ: Power Spinning Cardio Blast" />
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Bộ môn / Danh mục</label>
                  <select class="form-control" [(ngModel)]="newClassForm.category" name="category">
                    <option value="HIIT">HIIT Đốt mỡ</option>
                    <option value="YOGA">Yoga Zen Harmony</option>
                    <option value="BOXING">Boxing & Kickboxing</option>
                    <option value="BODYPUMP">BodyPump Thể hình</option>
                    <option value="SPINNING">Spinning Xe đạp</option>
                    <option value="PILATES">Pilates Cân chỉnh</option>
                  </select>
                </div>
                <div class="form-group">
                  <label class="form-label">Thứ trong tuần</label>
                  <select class="form-control" [(ngModel)]="newClassForm.dayOfWeek" name="dayOfWeek">
                    <option *ngFor="let d of days" [value]="d">{{ d }}</option>
                  </select>
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Giờ bắt đầu</label>
                  <input type="text" class="form-control" [(ngModel)]="newClassForm.startTime" name="startTime" placeholder="18:00" />
                </div>
                <div class="form-group">
                  <label class="form-label">Giờ kết thúc</label>
                  <input type="text" class="form-control" [(ngModel)]="newClassForm.endTime" name="endTime" placeholder="19:15" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Huấn luyện viên phụ trách</label>
                  <select class="form-control" [(ngModel)]="newClassForm.trainerId" name="trainerId">
                    <option *ngFor="let t of gymData.trainers()" [value]="t.id">
                      {{ t.fullName }} ({{ t.nickname }})
                    </option>
                  </select>
                </div>
                <div class="form-group">
                  <label class="form-label">Phòng tập / Studio</label>
                  <select class="form-control" [(ngModel)]="newClassForm.roomId" name="roomId">
                    <option *ngFor="let r of gymData.rooms()" [value]="r.id">
                      {{ r.name }}
                    </option>
                  </select>
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Số học viên tối đa</label>
                  <input type="number" class="form-control" [(ngModel)]="newClassForm.maxParticipants" name="maxParticipants" />
                </div>
                <div class="form-group">
                  <label class="form-label">Cường độ vận động</label>
                  <select class="form-control" [(ngModel)]="newClassForm.intensity" name="intensity">
                    <option value="LOW">Nhẹ nhàng (LOW)</option>
                    <option value="MEDIUM">Vừa phải (MEDIUM)</option>
                    <option value="HIGH">Cường độ cao (HIGH)</option>
                    <option value="EXTREME">Cực hạn (EXTREME)</option>
                  </select>
                </div>
              </div>

              <div class="form-group">
                <label class="form-label">Mô tả chi tiết bài tập</label>
                <textarea class="form-control" rows="2" [(ngModel)]="newClassForm.description" name="description"></textarea>
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showAddModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Xếp Lịch Lớp</button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .schedule-page {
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
    .subtitle {
      font-size: 0.85rem;
      color: #94a3b8;
    }

    .day-tabs {
      display: flex;
      gap: 8px;
      overflow-x: auto;
      padding-bottom: 4px;
    }
    .day-tabs button {
      padding: 10px 18px;
      border-radius: 10px;
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      color: #94a3b8;
      font-size: 0.85rem;
      font-weight: 700;
      cursor: pointer;
      white-space: nowrap;
      transition: all 0.2s;
    }
    .day-tabs button:hover {
      border-color: rgba(255, 255, 255, 0.2);
      color: #fff;
    }
    .day-tabs button.active {
      background: #22c55e;
      color: #060e20;
      border-color: #22c55e;
    }

    .classes-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
      gap: 18px;
    }
    .class-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 14px;
      padding: 20px;
      display: flex;
      flex-direction: column;
      gap: 12px;
      transition: all 0.2s;
    }
    .class-card:hover {
      border-color: rgba(34, 197, 94, 0.3);
      transform: translateY(-2px);
    }

    .class-card-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .category-tag {
      background: rgba(34, 197, 94, 0.15);
      color: #22c55e;
      font-size: 0.72rem;
      font-weight: 800;
      padding: 3px 8px;
      border-radius: 4px;
      letter-spacing: 0.05em;
    }
    .intensity-badge {
      font-size: 0.65rem;
      font-weight: 800;
      padding: 2px 6px;
      border-radius: 4px;
    }
    .intensity-low { background: #3b82f6; color: #fff; }
    .intensity-medium { background: #06b6d4; color: #000; }
    .intensity-high { background: #f59e0b; color: #000; }
    .intensity-extreme { background: #ef4444; color: #fff; }

    .class-title {
      font-size: 1.1rem;
      line-height: 1.3;
    }
    .class-desc {
      font-size: 0.8rem;
      color: #94a3b8;
      line-height: 1.4;
    }

    .class-details {
      display: flex;
      flex-direction: column;
      gap: 6px;
      background: #131b2e;
      border-radius: 10px;
      padding: 12px;
      font-size: 0.82rem;
    }
    .cd-row {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .cd-row .icon {
      font-size: 0.9rem;
    }

    .cap-bar-wrapper {
      height: 6px;
      background: #131b2e;
      border-radius: 3px;
      overflow: hidden;
    }
    .cap-fill {
      height: 100%;
      background: #22c55e;
      border-radius: 3px;
      transition: width 0.3s;
    }
    .cap-fill.full {
      background: #ef4444;
    }

    .class-card-footer {
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-top: auto;
      padding-top: 6px;
    }
    .status-pill {
      font-size: 0.72rem;
      font-weight: 700;
      color: #22c55e;
    }
    .status-pill.full {
      color: #ef4444;
    }

    .no-classes {
      grid-column: 1 / -1;
      text-align: center;
      padding: 60px 20px;
      background: #0b1326;
      border-radius: 12px;
      color: #64748b;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 12px;
    }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }
  `]
})
export class ScheduleManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  days = ['Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy', 'Chủ Nhật'];
  selectedDay = signal<string>('Thứ Hai');
  showAddModal = signal(false);

  newClassForm = {
    title: '',
    category: 'HIIT' as WorkoutClass['category'],
    roomId: 'ROM-03',
    trainerId: 'TRN-01',
    dayOfWeek: 'Thứ Hai',
    startTime: '18:00',
    endTime: '19:00',
    maxParticipants: 16,
    intensity: 'HIGH' as WorkoutClass['intensity'],
    description: ''
  };

  classesForDay() {
    return this.gymData.classes().filter(c => c.dayOfWeek === this.selectedDay());
  }

  openAddModal() {
    this.newClassForm.dayOfWeek = this.selectedDay();
    this.showAddModal.set(true);
  }

  saveNewClass() {
    if (!this.newClassForm.title) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng nhập tên lớp học!');
      return;
    }

    const trainer = this.gymData.trainers().find(t => t.id === this.newClassForm.trainerId);
    const room = this.gymData.rooms().find(r => r.id === this.newClassForm.roomId);

    this.gymData.addClass({
      title: this.newClassForm.title,
      category: this.newClassForm.category,
      roomId: this.newClassForm.roomId,
      roomName: room?.name || 'Studio Group-X',
      trainerId: this.newClassForm.trainerId,
      trainerName: trainer?.fullName || 'HLV Apex',
      dayOfWeek: this.newClassForm.dayOfWeek,
      startTime: this.newClassForm.startTime,
      endTime: this.newClassForm.endTime,
      maxParticipants: this.newClassForm.maxParticipants,
      currentParticipants: 0,
      intensity: this.newClassForm.intensity,
      status: 'UPCOMING',
      description: this.newClassForm.description || 'Lớp học nâng cao thể lực và sức bền.'
    });

    this.toast.success('Thành công', `Đã thêm lớp ${this.newClassForm.title} vào ${this.newClassForm.dayOfWeek}!`);
    this.showAddModal.set(false);
  }

  deleteClass(id: string) {
    if (confirm('Bạn có chắc chắn muốn hủy ca lớp học này?')) {
      this.gymData.deleteClass(id);
      this.toast.info('Đã xóa', 'Lớp học đã được xóa khỏi thời khóa biểu.');
    }
  }
}
