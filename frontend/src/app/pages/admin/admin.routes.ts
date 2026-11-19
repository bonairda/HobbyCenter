import { Routes } from '@angular/router';
import { permissionGuard } from '../../core/auth/guards';

export const ADMIN_ROUTES: Routes = [
  { path: '', loadComponent: () => import('./admin-home').then((m) => m.AdminHome) },
  {
    path: 'users',
    canActivate: [permissionGuard('admin.user.read')],
    loadComponent: () => import('./admin-users').then((m) => m.AdminUsers),
  },
];
