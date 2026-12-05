import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterOutlet, RouterLink, RouterLinkActive } from '@angular/router';
import { SidebarComponent } from '../sidebar/sidebar.component';
import { HeaderComponent } from '../header/header.component';
import { ToastComponent } from '../toast/toast.component';
import { ChatbotWidgetComponent } from '../chatbot/chatbot-widget.component';
import { GpIconComponent } from '../icon/gp-icon.component';
import { AuthService } from '../../../core/services/auth.service';
import { TranslatePipe } from '../../pipes/translate.pipe';

@Component({
  selector: 'app-main-layout',
  standalone: true,
  imports: [
    CommonModule,
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    SidebarComponent,
    HeaderComponent,
    ToastComponent,
    ChatbotWidgetComponent,
    GpIconComponent,
    TranslatePipe
  ],
  template: `
    <div class="gp-shell" [class.has-mobile-nav]="auth.isMember()">
      <app-sidebar
        [mobileOpen]="sidebarOpen()"
        (closeMobile)="sidebarOpen.set(false)"
      ></app-sidebar>

      <div class="gp-main-col">
        <app-header (toggleSidebar)="sidebarOpen.set(!sidebarOpen())"></app-header>

        <main class="gp-content">
          <router-outlet></router-outlet>
        </main>
      </div>

      <!-- Sticky Mobile Bottom Navigation for Member Portal (<= 768px) -->
      <nav class="gp-mobile-bottom-nav" *ngIf="auth.isMember()" [attr.aria-label]="'navigation.mobileNavAria' | t">
        <a routerLink="/portal/dashboard" routerLinkActive="active" class="gp-mb-link">
          <app-gp-icon name="home" [size]="18"></app-gp-icon>
          <span>{{ 'navigation.mobileHome' | t }}</span>
        </a>
        <a routerLink="/portal/booking" routerLinkActive="active" class="gp-mb-link">
          <app-gp-icon name="calendar" [size]="18"></app-gp-icon>
          <span>{{ 'navigation.mobileBooking' | t }}</span>
        </a>
        <a routerLink="/portal/my-qr" routerLinkActive="active" class="gp-mb-link gp-mb-qr">
          <app-gp-icon name="qr" [size]="18"></app-gp-icon>
          <span>{{ 'navigation.mobileQr' | t }}</span>
        </a>
        <a routerLink="/portal/history" routerLinkActive="active" class="gp-mb-link">
          <app-gp-icon name="history" [size]="18"></app-gp-icon>
          <span>{{ 'navigation.mobileHistory' | t }}</span>
        </a>
        <a routerLink="/portal/payment" routerLinkActive="active" class="gp-mb-link">
          <app-gp-icon name="payments" [size]="18"></app-gp-icon>
          <span>{{ 'navigation.mobilePackage' | t }}</span>
        </a>
      </nav>

      <app-chatbot-widget></app-chatbot-widget>
      <app-toast></app-toast>
    </div>
  `,
  styles: [`
    .gp-shell {
      display: flex;
      min-height: 100vh;
      background: var(--gp-bg);
    }

    .gp-main-col {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
    }

    .gp-content {
      flex: 1;
      padding: 24px 28px 36px;
    }

    .gp-mobile-bottom-nav {
      display: none;
    }

    @media (max-width: 1024px) {
      .gp-content {
        padding: 20px 18px 28px;
      }
    }

    @media (max-width: 768px) {
      .gp-content {
        padding: 16px 14px 24px;
      }

      .gp-shell.has-mobile-nav .gp-content {
        padding-bottom: 78px;
      }

      .gp-mobile-bottom-nav {
        position: fixed;
        bottom: 0;
        left: 0;
        right: 0;
        height: 62px;
        background: var(--gp-surface);
        border-top: 1px solid var(--gp-border);
        display: grid;
        grid-template-columns: repeat(5, 1fr);
        align-items: center;
        z-index: 35;
        box-shadow: 0 -2px 12px rgba(20, 43, 77, 0.06);
      }

      .gp-mb-link {
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 3px;
        text-decoration: none;
        color: var(--gp-muted);
        font-size: 11px;
        font-weight: 500;
        padding: 4px 2px;
      }

      .gp-mb-link.active {
        color: var(--gp-primary);
        font-weight: 700;
      }
    }
  `]
})
export class MainLayoutComponent {
  readonly auth = inject(AuthService);
  sidebarOpen = signal(false);
}
