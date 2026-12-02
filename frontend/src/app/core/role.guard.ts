import { inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { Role } from './models';

/**
 * canMatch (not canActivate): if the role doesn't match, the lazy chunk for that area is never even
 * downloaded. One Angular app, two audiences, separated at the route boundary.
 */
export function roleGuard(...roles: Role[]): CanMatchFn {
  return () => {
    const auth = inject(AuthService);
    const router = inject(Router);
    if (!auth.user) return router.parseUrl('/login');
    return auth.hasRole(...roles) ? true : router.parseUrl(auth.homeUrl());
  };
}
