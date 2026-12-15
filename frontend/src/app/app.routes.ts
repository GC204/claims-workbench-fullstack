import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: 'caseload',
    loadComponent: () => import('./pages/caseload/caseload').then((module) => module.Caseload),
  },
  {
    path: 'claims/:id',
    loadComponent: () => import('./pages/claim-detail/claim-detail').then((module) => module.ClaimDetail),
  },
  {
    path: '',
    pathMatch: 'full',
    redirectTo: 'caseload',
  },
  {
    path: '**',
    redirectTo: 'caseload',
  },
];
