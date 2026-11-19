import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GymDataService } from '../../../core/services/gym-data.service';
import { ToastService } from '../../../core/services/toast.service';
import { GymPackage } from '../../../core/models/gym.model';

@Component({
  selector: 'app-package-management',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="packages-page">
      <div class="page-header">
        <div>
          <h2>Quản Lý Gói Tập & Bảng Giá Apex</h2>
          <p class="subtitle">Cấu hình các hạng thẻ thành viên, quyền lợi sauna, buổi PT và khuyến mãi</p>
        </div>
        <button class="btn btn-primary" (click)="showAddModal.set(true)">
          + Thêm Gói Tập Mới
        </button>
      </div>

      <!-- PACKAGES GRID -->
      <div class="packages-grid">
        <div 
          *ngFor="let p of gymData.packages()" 
          class="package-card"
          [class.popular]="p.isPopular"
        >
          <div class="popular-badge" *ngIf="p.isPopular">PHỔ BIẾN NHẤT ★</div>

          <div class="pkg-header">
            <span class="category-tag font-mono">{{ p.category }}</span>
            <span class="duration-tag">{{ p.durationMonths }} Tháng</span>
          </div>

          <h3 class="pkg-name">{{ p.name }}</h3>
          <p class="pkg-desc">{{ p.description }}</p>

          <div class="price-box">
            <span class="price-val font-mono">{{ p.price | number }} <small>đ</small></span>
            <span class="orig-price font-mono" *ngIf="p.originalPrice">{{ p.originalPrice | number }} đ</span>
          </div>

          <!-- Feature Perks -->
          <div class="perks-list">
            <div *ngFor="let f of p.features" class="perk-item">
              <span class="check-icon">✓</span>
              <span>{{ f }}</span>
            </div>
          </div>

          <div class="extra-tags">
            <span class="extra-pill" *ngIf="p.ptSessionsIncluded > 0">
              🏋️ Tặng {{ p.ptSessionsIncluded }} Buổi PT 1-1
            </span>
            <span class="extra-pill" *ngIf="p.allowSauna">
              🧖 Xông hơi Sauna
            </span>
            <span class="extra-pill" *ngIf="p.allowGuests">
              👥 Dẫn theo 1 bạn
            </span>
          </div>

          <div class="card-footer">
            <span class="status-indicator" [class.inactive]="p.status === 'INACTIVE'">
              ● {{ p.status === 'ACTIVE' ? 'Đang áp dụng' : 'Tạm dừng' }}
            </span>
            <div class="card-actions">
              <button class="btn-icon text-red" (click)="deletePackage(p.id)" title="Xóa gói">🗑️</button>
            </div>
          </div>
        </div>
      </div>

      <!-- MODAL: ADD PACKAGE -->
      <div class="modal-backdrop" *ngIf="showAddModal()">
        <div class="modal-card">
          <div class="modal-header">
            <h3 class="modal-title">Thêm Gói Tập Mới</h3>
            <button class="btn-icon" (click)="showAddModal.set(false)">✕</button>
          </div>
          <div class="modal-body">
            <form (ngSubmit)="savePackage()">
              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Tên gói tập *</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.name" name="name" required placeholder="ví dụ: VIP Platinum Athletics" />
                </div>
                <div class="form-group">
                  <label class="form-label">Mã gói (Code)</label>
                  <input type="text" class="form-control" [(ngModel)]="newForm.code" name="code" placeholder="PLT-12M" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Thời hạn (Tháng)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.durationMonths" name="durationMonths" />
                </div>
                <div class="form-group">
                  <label class="form-label">Phân hạng</label>
                  <select class="form-control" [(ngModel)]="newForm.category" name="category">
                    <option value="BASIC">BASIC</option>
                    <option value="SILVER">SILVER</option>
                    <option value="GOLD">GOLD</option>
                    <option value="DIAMOND">DIAMOND</option>
                    <option value="PT_ONLY">PT CHUYÊN BIỆT</option>
                  </select>
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Giá niêm yết (VNĐ) *</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.price" name="price" required />
                </div>
                <div class="form-group">
                  <label class="form-label">Giá gốc (Gạch ngang nếu có)</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.originalPrice" name="originalPrice" />
                </div>
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label class="form-label">Số buổi PT 1-1 tặng kèm</label>
                  <input type="number" class="form-control" [(ngModel)]="newForm.ptSessionsIncluded" name="ptSessionsIncluded" />
                </div>
                <div class="form-group checkbox-row">
                  <label><input type="checkbox" [(ngModel)]="newForm.allowSauna" name="allowSauna" /> Có Sauna</label>
                  <label><input type="checkbox" [(ngModel)]="newForm.allowGuests" name="allowGuests" /> Dẫn bạn bè</label>
                </div>
              </div>

              <div class="form-group">
                <label class="form-label">Các đặc quyền (mỗi dòng 1 quyền lợi)</label>
                <textarea class="form-control" rows="3" [(ngModel)]="newForm.featuresText" name="featuresText" placeholder="Tập không giới hạn giờ&#10;Miễn phí khăn tập"></textarea>
              </div>

              <div class="modal-footer">
                <button type="button" class="btn btn-secondary" (click)="showAddModal.set(false)">Hủy</button>
                <button type="submit" class="btn btn-primary">Lưu Gói Tập</button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .packages-page {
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

    .packages-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
      gap: 20px;
    }
    .package-card {
      background: #0b1326;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 18px;
      padding: 24px;
      display: flex;
      flex-direction: column;
      gap: 14px;
      position: relative;
      transition: all 0.2s;
    }
    .package-card:hover {
      transform: translateY(-3px);
      border-color: rgba(34, 197, 94, 0.4);
    }
    .package-card.popular {
      border-color: #22c55e;
      background: linear-gradient(180deg, #0f1c2d 0%, #0b1326 100%);
      box-shadow: 0 10px 30px rgba(34, 197, 94, 0.15);
    }

    .popular-badge {
      position: absolute;
      top: -12px;
      left: 50%;
      transform: translateX(-50%);
      background: #22c55e;
      color: #060e20;
      font-size: 0.68rem;
      font-weight: 800;
      padding: 4px 12px;
      border-radius: 9999px;
      letter-spacing: 0.06em;
    }

    .pkg-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-top: 4px;
    }
    .category-tag {
      font-size: 0.72rem;
      font-weight: 800;
      color: #22c55e;
      background: rgba(34, 197, 94, 0.12);
      padding: 3px 8px;
      border-radius: 4px;
    }
    .duration-tag {
      font-size: 0.75rem;
      color: #94a3b8;
      font-weight: 700;
    }

    .pkg-name {
      font-size: 1.25rem;
    }
    .pkg-desc {
      font-size: 0.8rem;
      color: #94a3b8;
      line-height: 1.4;
    }

    .price-box {
      display: flex;
      align-items: baseline;
      gap: 10px;
      margin: 4px 0;
    }
    .price-val {
      font-size: 1.8rem;
      font-weight: 800;
      color: #f1f5f9;
    }
    .price-val small {
      font-size: 0.9rem;
      color: #94a3b8;
    }
    .orig-price {
      font-size: 0.85rem;
      color: #64748b;
      text-decoration: line-through;
    }

    .perks-list {
      display: flex;
      flex-direction: column;
      gap: 8px;
      background: #131b2e;
      padding: 14px;
      border-radius: 12px;
      font-size: 0.8rem;
    }
    .perk-item {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      line-height: 1.35;
    }
    .check-icon {
      color: #22c55e;
      font-weight: 800;
    }

    .extra-tags {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }
    .extra-pill {
      font-size: 0.7rem;
      padding: 4px 8px;
      background: rgba(6, 182, 212, 0.12);
      color: #06b6d4;
      border-radius: 6px;
      border: 1px solid rgba(6, 182, 212, 0.25);
    }

    .card-footer {
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-top: auto;
      border-top: 1px solid rgba(255, 255, 255, 0.06);
      padding-top: 14px;
    }
    .status-indicator {
      font-size: 0.75rem;
      color: #22c55e;
      font-weight: 700;
    }
    .status-indicator.inactive {
      color: #ef4444;
    }

    .form-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 14px;
    }
    .checkbox-row {
      display: flex;
      align-items: center;
      gap: 16px;
      margin-top: 28px;
    }
    .checkbox-row label {
      display: flex;
      align-items: center;
      gap: 6px;
      font-size: 0.82rem;
      cursor: pointer;
    }
  `]
})
export class PackageManagementComponent {
  gymData = inject(GymDataService);
  toast = inject(ToastService);

  showAddModal = signal(false);

  newForm = {
    name: '',
    code: '',
    durationMonths: 6,
    category: 'GOLD' as GymPackage['category'],
    price: 5000000,
    originalPrice: 6500000,
    ptSessionsIncluded: 3,
    allowSauna: true,
    allowGuests: false,
    featuresText: 'Tập luyện toàn diện khung giờ\nTham gia các lớp Yoga, HIIT'
  };

  savePackage() {
    if (!this.newForm.name || !this.newForm.price) {
      this.toast.warning('Thiếu thông tin', 'Vui lòng nhập tên và giá gói tập!');
      return;
    }

    const feats = this.newForm.featuresText.split('\n').map(f => f.trim()).filter(f => !!f);

    this.gymData.addPackage({
      name: this.newForm.name,
      code: this.newForm.code || 'PKG-CUSTOM',
      durationMonths: this.newForm.durationMonths,
      category: this.newForm.category,
      price: this.newForm.price,
      originalPrice: this.newForm.originalPrice,
      description: 'Gói thành viên chất lượng cao tại Apex Gym.',
      features: feats.length ? feats : ['Tập luyện thiết bị tạ & Cardio'],
      isPopular: false,
      status: 'ACTIVE',
      ptSessionsIncluded: this.newForm.ptSessionsIncluded,
      allowSauna: this.newForm.allowSauna,
      allowGuests: this.newForm.allowGuests
    });

    this.toast.success('Thành công', `Đã thêm gói tập ${this.newForm.name}!`);
    this.showAddModal.set(false);
  }

  deletePackage(id: string) {
    if (confirm('Bạn có chắc chắn muốn xóa gói tập này?')) {
      this.gymData.deletePackage(id);
      this.toast.info('Đã xóa', 'Gói tập đã được xóa khỏi bảng giá.');
    }
  }
}
