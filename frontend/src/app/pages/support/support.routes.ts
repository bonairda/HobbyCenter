import { Routes } from '@angular/router';

/** Ayuda y sugerencias (/support, ADR-122). */
export const SUPPORT_ROUTES: Routes = [
  { path: '', loadComponent: () => import('./support-home').then((m) => m.SupportHome) },
  { path: 'new', loadComponent: () => import('./support-new').then((m) => m.SupportNew) },
  { path: ':id', loadComponent: () => import('./support-ticket').then((m) => m.SupportTicket) },
];
