import { Injectable, signal } from '@angular/core';

export interface Toast {
  id: string;
  type: 'success' | 'error' | 'warning' | 'info';
  title: string;
  message: string;
}

@Injectable({
  providedIn: 'root'
})
export class ToastService {
  toasts = signal<Toast[]>([]);

  show(type: Toast['type'], title: string, message = '', duration = 4000) {
    const id = 'toast-' + Date.now() + Math.random();
    const newToast: Toast = { id, type, title, message };
    
    this.toasts.update(list => [...list, newToast]);

    setTimeout(() => {
      this.remove(id);
    }, duration);
  }

  success(title: string, message = '') {
    this.show('success', title, message);
  }

  error(title: string, message = '') {
    this.show('error', title, message);
  }

  warning(title: string, message = '') {
    this.show('warning', title, message);
  }

  info(title: string, message = '') {
    this.show('info', title, message);
  }

  remove(id: string) {
    this.toasts.update(list => list.filter(t => t.id !== id));
  }
}
