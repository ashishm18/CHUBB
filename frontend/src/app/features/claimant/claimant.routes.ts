import { Routes } from '@angular/router';

export const CLAIMANT_ROUTES: Routes = [
  { path: '', loadComponent: () => import('./my-claims.component').then(m => m.MyClaimsComponent) },
  { path: 'new', loadComponent: () => import('./new-claim.component').then(m => m.NewClaimComponent) },
  { path: 'claims/:id', loadComponent: () => import('../claim/claim-detail.component').then(m => m.ClaimDetailComponent) }
];
