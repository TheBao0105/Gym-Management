import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { AuthService } from '../services/auth.service';

export const guestGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const currentUser = auth.currentUser();

  if (auth.isLoggedIn() && currentUser) {
    auth.redirectByRole(currentUser.role);
    return false;
  }

  return true;
};
