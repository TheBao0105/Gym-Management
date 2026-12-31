import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { AuthService, authTarget } from '../services/auth.service';

export const guestGuard: CanActivateFn = route => {
  const auth = inject(AuthService);
  const currentUser = auth.currentUser();

  if (auth.isLoggedIn() && currentUser) {
    auth.redirectByRole(currentUser.role, authTarget(route.queryParamMap));
    return false;
  }

  return true;
};
