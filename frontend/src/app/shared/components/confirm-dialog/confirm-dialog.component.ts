import { Component, input, output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TranslatePipe } from '../../pipes/translate.pipe';

@Component({
  selector: 'app-confirm-dialog',
  standalone: true,
  imports: [CommonModule, FormsModule, TranslatePipe],
  templateUrl: './confirm-dialog.component.html',
  styleUrl: './confirm-dialog.component.scss'
})
export class ConfirmDialogComponent {
  open = input<boolean>(false);
  title = input<string>('');
  message = input<string>('');
  confirmText = input<string>('');
  cancelText = input<string>('');
  variant = input<'danger' | 'warning' | 'primary'>('danger');
  loading = input<boolean>(false);
  showReasonInput = input<boolean>(false);
  requireReason = input<boolean>(false);
  reasonLabel = input<string>('');
  reasonPlaceholder = input<string>('');

  confirmed = output<string>();
  cancelled = output<void>();

  reasonText = '';

  onBackdropClick(): void {
    if (!this.loading()) {
      this.cancelled.emit();
    }
  }

  confirmAction(): void {
    const val = this.reasonText.trim();
    this.confirmed.emit(val);
    this.reasonText = '';
  }
}
