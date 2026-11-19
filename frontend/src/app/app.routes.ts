import { Routes } from '@angular/router';
import { Shell } from './layout/shell/shell';

/** Mapa de rutas: ver Documentacion/06-navegacion-y-pantallas.md. */
export const routes: Routes = [
  {
    path: '',
    component: Shell,
    children: [
      { path: '', loadComponent: () => import('./pages/home/home').then((m) => m.Home) },
      {
        path: '**',
        loadComponent: () => import('./pages/not-found/not-found').then((m) => m.NotFound),
      },
    ],
  },
];
