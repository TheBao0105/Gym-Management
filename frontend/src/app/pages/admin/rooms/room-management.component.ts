import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { GymRoom } from '../../../core/models/gym.model';

@Component({
  selector: 'app-room-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="rooms-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Phòng Tập & Cơ Sở Vật Chất</h2>
          <p class="subtitle">Giám sát công suất sàn, trạng thái máy móc thiết bị và bảo trì</p>
        </div>
        <button class="btn btn-primary" (click)="showAddModal.set(true)">
          + Thêm Khu Vực Mới
        </button>
      </div>

      <!-- ROOMS GRID -->
      <div class="rooms-grid">
        <div *ngFor="let r of gymData.rooms()" class="room-card">
          <div class="room-card-header">
            <span class="room-code font-mono">{{ r.code }}</span>
            <div class="status-selector">
              <span 
                class="badge"
                [ngClass]="{
                  'badge-success': r.status === 'OPEN',
                  'badge-warning': r.status === 'CLEANING',
                  'badge-danger': r.status === 'MAINTENANCE'
                }"
              >
                {{ r.status === 'OPEN' ? 'ĐANG MỞ CỬA' : (r.status === 'CLEANING' ? 'ĐANG DỌN DẸP' : 'ĐANG BẢO TRÌ') }}
              </span>
            </div>
          </div>

          <h3 class="room-name">{{ r.name }}</h3>
          <p class="room-desc">{{ r.description }}</p>

          <!-- OCCUPANCY BAR -->
          <div class="occupancy-section">
            <div class="occ-header">
              <span>CÔNG SUẤT HIỆN TẠI:</span>
              <strong>{{ r.currentOccupancy }} / {{ r.capacity }} Người ({{ ((r.currentOccupancy / r.capacity) * 100).toFixed(0) }}%)</strong>
            </div>
            <div class="progress-bar">
              <div 
                class="fill" 
                [style.width.%]="(r.currentOccupancy / r.capacity) * 100"
                [class.danger]="(r.currentOccupancy / r.capacity) > 0.85"
              ></div>
            </div>
          </div>

          <!-- HIGHLIGHTS -->
          <div class="equip-box">
            <small>Thiết bị trọng điểm ({{ r.equipmentCount }} máy):</small>
            <div class="equip-tags">
              <span *ngFor="let eq of r.equipmentHighlights" class="eq-tag">{{ eq }}</span>
            </div>
          </div>

          <div class="room-footer">
            <span class="manager-text">Phụ trách: <strong>{{ r.managerStaffName }}</strong></span>
            <div class="room-actions">
              <button class="btn-icon" (click)="toggleStatus(r)" title="Đổi trạng thái bảo trì/mở cửa">⚙️</button>
              <button class="btn-icon text-red" (click)="deleteRoom(r.id)" title="Xóa">🗑️</button>
            </div>
          </div>
        </div>
      </div>

      <!-- MODAL: ADD ROOM -->
      <div class="modal-backdrop" *ngIf="showAddModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Thêm Phòng / Khu Vực Mới</h3>
            <button class="btn-icon" (click)="showAddModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="saveRoom()">
              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Tên khu vực / phòng *</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.name" name="name" required placeholder="ví dụ: Studio Pilates Reformer" />
                </div>
                <div class="form-group">
                  <label class="form-label">Mã phòng *</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.code" name="code" required placeholder="R-PILATES" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Sức chứa tối đa (người)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.capacity" name="capacity" />
                </div>
                <div class="form-group">
                  <label class="form-label">Số lượng máy móc/thiết bị</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.equipmentCount" name="equipmentCount" />
                </div>
              </div>

              <div class="form-group">
                <label class="form-label">Người phụ trách giám sát</label>
                <input type="text" class="form-control" [(ngModel)]="newForm.managerStaffName" name="managerStaffName" placeholder="HLV Tuấn Anh" />
              </div>

              <div class="form-group">
                <label class="form-label">Mô tả tiện ích</label>
                <textarea class="form-control" rows="2" [(ngModel)]="newForm.description" name="description"></textarea>
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showAddModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Lưu Khu Vực</button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .rooms-page {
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

    .rooms-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
      gap: 20px;
    }
    .room-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 16px;
      padding: 22px;
      display: flex;
      flex-direction: column;
      gap: 14px;
      transition: all 0.2s;
    }
    .room-card:hover {
      border-color: rgba(34, 197, 94, 0.3);
      transform: translateY(-2px);
    }

    .room-card-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .room-code {
      font-size: 0.75rem;
      color: #22c55e;
      background: rgba(34, 197, 94, 0.1);
      padding: 3px 8px;
      border-radius: 4px;
    }

    .room-name {
      font-size: 1.15rem;
      line-height: 1.3;
    }
    .room-desc {
      font-size: 0.82rem;
      color: #94a3b8;
      line-height: 1.4;
    }

    .occupancy-section {
      background: #131b2e;
      padding: 12px;
      border-radius: 10px;
    }
    .occ-header {
      display: flex;
      justify-content: space-between;
      font-size: 0.75rem;
      margin-bottom: 6px;
    }
    .occ-header span { color: #64748b; font-weight: 700; }
    .progress-bar {
      height: 6px;
      background: #0b1326;
      border-radius: 3px;
      overflow: hidden;
    }
    .progress-bar .fill {
      height: 100%;
      background: #22c55e;
      transition: width 0.3s;
    }
    .progress-bar .fill.danger {
      background: #ef4444;
    }

    .equip-box small {
      display: block;
      font-size: 0.72rem;
      color: #64748b;
      margin-bottom: 6px;
      font-weight: 700;
    }
    .equip-tags {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }
    .eq-tag {
      font-size: 0.7rem;
      background: #131b2e;
      color: #cbd5e1;
      padding: 3px 8px;
      border-radius: 4px;
      border: 1px solid rgba(255, 255, 255, 0.06);
    }

    .room-footer {
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-top: auto;
      border-top: 1px solid rgba(255, 255, 255, 0.06);
      padding-top: 12px;
    }
    .manager-text {
      font-size: 0.78rem;
      color: #94a3b8;
    }
    .manager-text strong {
      color: #f1f5f9;
    }
    .room-actions {
      display: flex;
      gap: 6px;
    }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }
  `]
})
export class RoomManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  showAddModal = signal(false);

  newForm = {
    name: '',
    code: '',
    capacity: 30,
    equipmentCount: 20,
    managerStaffName: 'Quản Lý Tuấn Anh',
    description: ''
  };

  saveRoom() {
    if (!this.newForm.name || !this.newForm.code) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng nhập tên và mã khu vực!');
      return;
    }

    this.gymData.addRoom({
      name: this.newForm.name,
      code: this.newForm.code,
      type: 'GYM_FLOOR',
      capacity: this.newForm.capacity,
      currentOccupancy: 0,
      equipmentCount: this.newForm.equipmentCount,
      status: 'OPEN',
      managerStaffName: this.newForm.managerStaffName,
      description: this.newForm.description || 'Khu vực tập luyện chất lượng cao.',
      equipmentHighlights: ['Thiết bị tiêu chuẩn Apex']
    });

    this.toast.success('Thành công', `Đã thêm phòng ${this.newForm.name}!`);
    this.showAddModal.set(false);
  }

  toggleStatus(r: GymRoom) {
    const nextStatus: GymRoom['status'] = r.status === 'OPEN' ? 'MAINTENANCE' : (r.status === 'MAINTENANCE' ? 'CLEANING' : 'OPEN');
    this.gymData.updateRoom(r.id, { status: nextStatus });
    this.toast.info('Trạng thái phòng', `${r.name} chuyển sang: ${nextStatus}`);
  }

  deleteRoom(id: string) {
    if (confirm('Bạn có chắc muốn xóa phòng/khu vực này?')) {
      this.gymData.deleteRoom(id);
      this.toast.info('Đã xóa', 'Khu vực đã được xóa khỏi hệ thống.');
    }
  }
}
