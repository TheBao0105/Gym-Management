import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { UserRole } from '../models/gym.model';

export const authGuard: CanActivateFn = (route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);

  const currentUser = auth.currentUser();
  if (!currentUser) {
    router.navigate(['/login']);
    return false;
  }

  const expectedRoles = route.data?.['roles'] as UserRole[] | undefined;
  if (expectedRoles && expectedRoles.length > 0) {
    if (!expectedRoles.includes(currentUser.role)) {
      // If member tries to access admin routes, redirect to member portal
      if (currentUser.role === 'MEMBER') {
        router.navigate(['/portal/dashboard']);
      } else {
        router.navigate(['/admin/dashboard']);
      }
      return false;
    }
  }

  return true;
};
