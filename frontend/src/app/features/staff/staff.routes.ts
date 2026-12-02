import { Routes } from '@angular/router';

export const STAFF_ROUTES: Routes = [
  { path: '', loadComponent: () => import('./worklist.component').then(m => m.WorklistComponent) },
  { path: 'workload', loadComponent: () => import('./workload.component').then(m => m.WorkloadComponent) },
  { path: 'exposure', loadComponent: () => import('./exposure.component').then(m => m.ExposureComponent) },
  { path: 'claims/:id', loadComponent: () => import('../claim/claim-detail.component').then(m => m.ClaimDetailComponent) }
];
