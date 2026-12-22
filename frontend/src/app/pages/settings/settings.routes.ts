import { Routes } from '@angular/router';
import { SettingsLayout } from './settings-layout';

export const SETTINGS_ROUTES: Routes = [
  {
    path: '',
    component: SettingsLayout,
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'profile' },
      {
        path: 'profile',
        loadComponent: () => import('./profile-settings').then((m) => m.ProfileSettings),
      },
      {
        path: 'account',
        loadComponent: () => import('./account-settings').then((m) => m.AccountSettings),
      },
      {
        path: 'security',
        loadComponent: () => import('./security-settings').then((m) => m.SecuritySettings),
      },
      {
        path: 'subscription',
        loadComponent: () => import('./subscription-settings').then((m) => m.SubscriptionSettings),
      },
      {
        path: 'privacy',
        loadComponent: () => import('./privacy-settings').then((m) => m.PrivacySettings),
      },
      {
        path: 'appearance',
        loadComponent: () => import('./appearance-settings').then((m) => m.AppearanceSettings),
      },
      {
        path: 'notifications',
        loadComponent: () => import('./notification-settings').then((m) => m.NotificationSettings),
      },
      {
        path: 'record',
        loadComponent: () => import('./record-settings').then((m) => m.RecordSettings),
      },
      {
        path: 'app',
        loadComponent: () => import('./app-settings').then((m) => m.AppSettings),
      },
      { path: 'data', loadComponent: () => import('./data-settings').then((m) => m.DataSettings) },
    ],
  },
];
