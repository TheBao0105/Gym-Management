import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { Trainer } from '../../../core/models/gym.model';

@Component({
  selector: 'app-trainer-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="trainers-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Huấn Luyện Viên Cá Nhân (PT)</h2>
          <p class="subtitle">Đội ngũ HLV thể hình, chuyên gia dinh dưỡng và giáo viên Group-X</p>
        </div>
        <button class="btn btn-primary" (click)="showAddModal.set(true)">
          + Thêm Huấn Luyện Viên
        </button>
      </div>

      <!-- TRAINERS GRID -->
      <div class="trainers-grid">
        <div *ngFor="let t of gymData.trainers()" class="trainer-card">
          <div class="card-header">
            <div class="avatar-box">
              <span class="avatar-text">{{ t.avatar }}</span>
              <span class="online-dot"></span>
            </div>
            <div class="rating-box">
              <span class="star">★</span>
              <strong>{{ t.rating }}</strong>
              <small>({{ t.reviewCount }} đánh giá)</small>
            </div>
          </div>

          <div class="card-body">
            <h3 class="trainer-name">{{ t.fullName }}</h3>
            <span class="trainer-nick text-cyan">{{ t.nickname }} • {{ t.experienceYears }} năm KN</span>

            <p class="trainer-bio">{{ t.bio }}</p>

            <div class="specialty-pills">
              <span *ngFor="let s of t.specialty" class="spec-pill">{{ s }}</span>
            </div>

            <div class="stats-row">
              <div class="stat-item">
                <span>HỌC VIÊN:</span>
                <strong>{{ t.totalClients }} Người</strong>
              </div>
              <div class="stat-item">
                <span>CA ĐANG KÈM:</span>
                <strong class="text-primary">{{ t.activeSessions }} Ca</strong>
              </div>
              <div class="stat-item">
                <span>GIÁ/GIỜ:</span>
                <strong class="font-mono text-cyan">{{ t.hourlyRate | number }}đ</strong>
              </div>
            </div>

            <div class="certifications-box">
              <small>Chứng chỉ:</small>
              <ul>
                <li *ngFor="let cert of t.certifications">✓ {{ cert }}</li>
              </ul>
            </div>
          </div>

          <div class="card-footer">
            <span class="font-mono text-muted">{{ t.phone }}</span>
            <div class="footer-actions">
              <button class="btn-icon text-red" (click)="deleteTrainer(t.id)" title="Xóa">🗑️</button>
            </div>
          </div>
        </div>
      </div>

      <!-- MODAL: ADD TRAINER -->
      <div class="modal-backdrop" *ngIf="showAddModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Thêm Huấn Luyện Viên Mới</h3>
            <button class="btn-icon" (click)="showAddModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="saveTrainer()">
              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Họ và tên *</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.fullName" name="fullName" required placeholder="Nguyễn Văn A" />
                </div>
                <div class="form-group">
                  <label class="form-label">Biệt danh (Nickname)</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.nickname" name="nickname" placeholder="Coach Kevin" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Số điện thoại *</label>
                  <input type="tel" class="form-control" [(ngModel)]="newForm.phone" name="phone" required placeholder="0901122334" />
                </div>
                <div class="form-group">
                  <label class="form-label">Email</label>
                  <input type="email" class="form-control" [(ngModel)]="newForm.email" name="email" placeholder="coach@apex.gym" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Giá thuê theo giờ (VNĐ)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.hourlyRate" name="hourlyRate" />
                </div>
                <div class="form-group">
                  <label class="form-label">Số năm kinh nghiệm</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.experienceYears" name="experienceYears" />
                </div>
              </div>

              <div class="form-group">
                <label class="form-label">Chuyên môn (phân tách bởi dấu phẩy)</label>
                <input type="text" class="form-control" [(ngModel)]="newForm.specialtyStr" name="specialtyStr" placeholder="Tăng cơ, Giảm mỡ, Boxing, Yoga" />
              </div>

              <div class="form-group">
                <label class="form-label">Giới thiệu ngắn (Bio)</label>
                <textarea class="form-control" rows="2" [(ngModel)]="newForm.bio" name="bio"></textarea>
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showAddModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Lưu Huấn Luyện Viên</button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .trainers-page {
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

    .trainers-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
      gap: 20px;
    }
    .trainer-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 16px;
      padding: 22px;
      display: flex;
      flex-direction: column;
      gap: 14px;
      transition: all 0.2s;
    }
    .trainer-card:hover {
      border-color: rgba(34, 197, 94, 0.3);
      transform: translateY(-2px);
    }

    .card-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .avatar-box {
      position: relative;
    }
    .avatar-text {
      width: 50px;
      height: 50px;
      border-radius: 12px;
      background: linear-gradient(135deg, #16a34a, #22c55e);
      color: #060e20;
      font-weight: 800;
      font-size: 1.2rem;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .online-dot {
      position: absolute;
      bottom: -2px;
      right: -2px;
      width: 10px;
      height: 10px;
      border-radius: 50%;
      background: #22c55e;
      border: 2px solid #0b1326;
    }
    .rating-box {
      display: flex;
      align-items: center;
      gap: 4px;
      background: #131b2e;
      padding: 4px 10px;
      border-radius: 9999px;
      font-size: 0.78rem;
    }
    .star { color: #f59e0b; }
    .rating-box small { color: #64748b; }

    .trainer-name {
      font-size: 1.15rem;
      margin-bottom: 2px;
    }
    .trainer-nick {
      font-size: 0.78rem;
      font-weight: 700;
      display: block;
      margin-bottom: 8px;
    }
    .trainer-bio {
      font-size: 0.8rem;
      color: #94a3b8;
      line-height: 1.4;
      margin-bottom: 12px;
    }

    .specialty-pills {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-bottom: 12px;
    }
    .spec-pill {
      background: #131b2e;
      color: #cbd5e1;
      font-size: 0.7rem;
      padding: 3px 8px;
      border-radius: 4px;
      border: 1px solid rgba(255, 255, 255, 0.06);
    }

    .stats-row {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 8px;
      background: #131b2e;
      padding: 10px;
      border-radius: 8px;
      text-align: center;
      margin-bottom: 12px;
    }
    .stat-item span {
      display: block;
      font-size: 0.65rem;
      color: #64748b;
      font-weight: 700;
      margin-bottom: 2px;
    }
    .stat-item strong {
      font-size: 0.82rem;
    }

    .certifications-box {
      font-size: 0.72rem;
      color: #94a3b8;
    }
    .certifications-box small {
      display: block;
      font-weight: 700;
      color: #64748b;
      margin-bottom: 4px;
    }
    .certifications-box ul {
      list-style: none;
      display: flex;
      flex-direction: column;
      gap: 2px;
    }

    .card-footer {
      display: flex;
      align-items: center;
      justify-content: space-between;
      border-top: 1px solid rgba(255, 255, 255, 0.06);
      padding-top: 12px;
      margin-top: auto;
      font-size: 0.8rem;
    }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }
  `]
})
export class TrainerManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  showAddModal = signal(false);

  newForm = {
    fullName: '',
    nickname: '',
    phone: '',
    email: '',
    hourlyRate: 400000,
    experienceYears: 5,
    specialtyStr: 'Tăng cơ, Giảm mỡ',
    bio: ''
  };

  saveTrainer() {
    if (!this.newForm.fullName || !this.newForm.phone) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng nhập họ tên và số điện thoại!');
      return;
    }

    const initials = this.newForm.fullName.split(' ').map(n => n[0]).join('').slice(0, 2).toUpperCase();
    const specs = this.newForm.specialtyStr.split(',').map(s => s.trim()).filter(s => !!s);

    this.gymData.addTrainer({
      code: 'PT-' + Math.floor(10 + Math.random() * 90),
      fullName: this.newForm.fullName,
      nickname: this.newForm.nickname || 'Coach',
      phone: this.newForm.phone,
      email: this.newForm.email || 'coach@apex.gym',
      specialty: specs.length ? specs : ['Fitness', 'Gym'],
      rating: 5.0,
      reviewCount: 1,
      totalClients: 0,
      activeSessions: 0,
      hourlyRate: this.newForm.hourlyRate,
      avatar: initials,
      bio: this.newForm.bio || 'Huấn luyện viên thể hình chuyên nghiệp Apex Gym.',
      certifications: ['NASM Certified Personal Trainer'],
      experienceYears: this.newForm.experienceYears,
      availableDays: ['Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu']
    });

    this.toast.success('Thành công', `Đã thêm HLV ${this.newForm.fullName}!`);
    this.showAddModal.set(false);
  }

  deleteTrainer(id: string) {
    if (confirm('Bạn có chắc chắn muốn xóa Huấn luyện viên này?')) {
      this.gymData.deleteTrainer(id);
      this.toast.info('Đã xóa', 'Huấn luyện viên đã được xóa khỏi hệ thống.');
    }
  }
}
