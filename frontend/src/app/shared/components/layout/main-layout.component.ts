import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterOutlet } from '@angular/router';
import { SidebarComponent } from '../sidebar/sidebar.component';
import { HeaderComponent } from '../header/header.component';
import { ToastComponent } from '../toast/toast.component';
import { ChatbotWidgetComponent } from '../chatbot/chatbot-widget.component';

@Component({
  selector: 'app-main-layout',
  standalone: true,
  imports: [
    CommonModule,
    RouterOutlet,
    SidebarComponent,
    HeaderComponent,
    ToastComponent,
    ChatbotWidgetComponent
  ],
  template: `
    <div class="layout-wrapper">
      <!-- SIDEBAR -->
      <app-sidebar></app-sidebar>

      <!-- MAIN CONTAINER -->
      <div class="main-viewport">
        <!-- TOP NAVBAR -->
        <app-header></app-header>

        <!-- ROUTER CONTENT AREA -->
        <main class="page-content">
          <router-outlet></router-outlet>
        </main>
      </div>

      <!-- FLOATING CHATBOT AI WIDGET -->
      <app-chatbot-widget></app-chatbot-widget>

      <!-- GLOBAL TOAST NOTIFICATIONS -->
      <app-toast></app-toast>
    </div>
  `,
  styles: [`
    .layout-wrapper {
      display: flex;
      min-height: 100vh;
      width: 100%;
      background-color: #060e20;
    }
    .main-viewport {
      flex: 1;
      display: flex;
      flex-direction: column;
      min-width: 0;
      overflow-x: hidden;
    }
    .page-content {
      flex: 1;
      padding: 24px 32px 60px 32px;
      overflow-y: auto;
    }

    @media (max-width: 1024px) {
      .page-content {
        padding: 18px 16px 60px 16px;
      }
    }
  `]
})
export class MainLayoutComponent {}
