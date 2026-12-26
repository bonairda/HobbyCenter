import { Routes } from '@angular/router';
import { permissionGuard } from '../../core/auth/guards';
import { AdminLayout } from './admin-layout';

export const ADMIN_ROUTES: Routes = [
  {
    path: '',
    component: AdminLayout,
    children: [
      { path: '', loadComponent: () => import('./admin-home').then((m) => m.AdminHome) },
      {
        path: 'shops',
        canActivate: [permissionGuard('shop.moderate')],
        loadComponent: () => import('./admin-shops').then((m) => m.AdminShops),
      },
      {
        path: 'setup',
        canActivate: [permissionGuard('admin.access')],
        loadComponent: () => import('./admin-setup').then((m) => m.AdminSetup),
      },
      {
        path: 'audit',
        canActivate: [permissionGuard('audit.read')],
        loadComponent: () => import('./admin-audit').then((m) => m.AdminAudit),
      },
      {
        path: 'performance',
        canActivate: [permissionGuard('audit.read')],
        loadComponent: () => import('./admin-performance').then((m) => m.AdminPerformance),
      },
      {
        path: 'announcements',
        canActivate: [permissionGuard('notification.broadcast')],
        loadComponent: () => import('./admin-announcements').then((m) => m.AdminAnnouncements),
      },
      {
        path: 'raffles',
        canActivate: [permissionGuard('notification.broadcast')],
        loadComponent: () => import('../raffles/raffle-manager').then((m) => m.RaffleManager),
      },
      {
        path: 'broadcasts',
        canActivate: [permissionGuard('notification.broadcast')],
        loadComponent: () => import('./admin-broadcasts').then((m) => m.AdminBroadcasts),
      },
      {
        path: 'users/:id',
        canActivate: [permissionGuard('admin.user.read')],
        loadComponent: () => import('./admin-person').then((m) => m.AdminPerson),
      },
      {
        path: 'roles',
        canActivate: [permissionGuard('admin.user.read')],
        loadComponent: () => import('./admin-roles').then((m) => m.AdminRoles),
      },
      {
        path: 'users',
        canActivate: [permissionGuard('admin.user.read')],
        loadComponent: () => import('./admin-users').then((m) => m.AdminUsers),
      },
      {
        path: 'hobbies',
        canActivate: [permissionGuard('config.read')],
        loadComponent: () => import('./config/admin-hobbies').then((m) => m.AdminHobbies),
      },
      {
        path: 'hobbies/:id',
        canActivate: [permissionGuard('config.read')],
        loadComponent: () => import('./config/admin-hobby-detail').then((m) => m.AdminHobbyDetail),
      },
      {
        path: 'content-types/:id/schema',
        canActivate: [permissionGuard('config.read')],
        loadComponent: () => import('./config/schema-editor').then((m) => m.SchemaEditor),
      },
      {
        path: 'items',
        canActivate: [permissionGuard('content.item.write')],
        loadComponent: () => import('./content/admin-items').then((m) => m.AdminItems),
      },
      {
        path: 'catalog-quality',
        canActivate: [permissionGuard('content.item.moderate')],
        loadComponent: () =>
          import('./content/admin-catalog-quality').then((m) => m.AdminCatalogQuality),
      },
      {
        path: 'import',
        canActivate: [permissionGuard('integration.manage')],
        loadComponent: () => import('./content/admin-import').then((m) => m.AdminImport),
      },
      {
        path: 'items/pending',
        canActivate: [permissionGuard('content.item.moderate')],
        loadComponent: () => import('./content/admin-pending').then((m) => m.AdminPending),
      },
      {
        path: 'reports',
        canActivate: [permissionGuard('moderation.report.manage')],
        loadComponent: () => import('./content/admin-reports').then((m) => m.AdminReports),
      },
      {
        path: 'support',
        canActivate: [permissionGuard('support.manage')],
        loadComponent: () => import('./admin-support').then((m) => m.AdminSupport),
      },
      {
        path: 'support/:id',
        canActivate: [permissionGuard('support.manage')],
        loadComponent: () => import('./admin-support-ticket').then((m) => m.AdminSupportTicket),
      },
      {
        path: 'navigation',
        canActivate: [permissionGuard('config.read')],
        loadComponent: () => import('./config/admin-navigation').then((m) => m.AdminNavigation),
      },
      {
        path: 'widgets',
        canActivate: [permissionGuard('config.read')],
        loadComponent: () => import('./config/admin-widgets').then((m) => m.AdminWidgets),
      },
      {
        path: 'integrations',
        canActivate: [permissionGuard('integration.manage')],
        loadComponent: () => import('./admin-integrations').then((m) => m.AdminIntegrations),
      },
      {
        path: 'news-sources',
        canActivate: [permissionGuard('news.manage')],
        loadComponent: () => import('./admin-news-sources').then((m) => m.AdminNewsSources),
      },
      {
        path: 'disputes',
        canActivate: [permissionGuard('marketplace.dispute.resolve')],
        loadComponent: () => import('./admin-disputes').then((m) => m.AdminDisputes),
      },
      {
        path: 'ai',
        canActivate: [permissionGuard('ai.manage')],
        loadComponent: () => import('./admin-ai').then((m) => m.AdminAi),
      },
      {
        path: 'releases',
        canActivate: [permissionGuard('system.release.manage')],
        loadComponent: () => import('./admin-releases').then((m) => m.AdminReleases),
      },
      {
        path: 'achievements',
        canActivate: [permissionGuard('achievement.manage')],
        loadComponent: () => import('./admin-achievements').then((m) => m.AdminAchievements),
      },
      {
        path: 'billing',
        canActivate: [permissionGuard('admin.billing.read')],
        loadComponent: () => import('./admin-billing').then((m) => m.AdminBilling),
      },
      {
        path: 'notifications',
        canActivate: [permissionGuard('config.read')],
        loadComponent: () =>
          import('./config/admin-notifications').then((m) => m.AdminNotifications),
      },
      {
        path: 'settings',
        canActivate: [permissionGuard('config.read')],
        loadComponent: () => import('./config/admin-settings').then((m) => m.AdminSettings),
      },
    ],
  },
];
