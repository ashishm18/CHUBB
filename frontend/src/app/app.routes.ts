import { Routes } from '@angular/router';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { roleGuard } from './core/role.guard';
import { AuthService } from './core/auth.service';

/** Sends "/" to the right home for the signed-in role. */
const homeRedirect = () => {
  const auth = inject(AuthService);
  return inject(Router).parseUrl(auth.user ? auth.homeUrl() : '/login');
};

/**
 * One app, two audiences. Each area is a lazily-loaded route tree guarded by role with canMatch,
 * so a claimant never downloads the staff bundle (and vice versa).
 */
export const routes: Routes = [
  { path: 'login', loadComponent: () => import('./features/auth/login.component').then(m => m.LoginComponent) },
  { path: 'claimant', canMatch: [roleGuard('CLAIMANT')],
    loadChildren: () => import('./features/claimant/claimant.routes').then(m => m.CLAIMANT_ROUTES) },
  { path: 'staff', canMatch: [roleGuard('HANDLER', 'MANAGER')],
    loadChildren: () => import('./features/staff/staff.routes').then(m => m.STAFF_ROUTES) },
  { path: '', pathMatch: 'full', canActivate: [homeRedirect], children: [] },
  { path: '**', redirectTo: '' }
];
