import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { UserRole } from '../models/api.models';

export const roleGuard: CanActivateFn = (route) => {
  const auth = inject(AuthService);
  const currentUser = auth.currentUser();

  if (!currentUser) {
    auth.clearSessionAndRedirect();
    return false;
  }

  const expectedRoles = route.data?.['roles'] as UserRole[] | undefined;
  if (expectedRoles && expectedRoles.length > 0 && !expectedRoles.includes(currentUser.role)) {
    auth.redirectByRole(currentUser.role);
    return false;
  }

  return true;
};
