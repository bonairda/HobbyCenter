import { openingGuard } from './core/navigation/start.service';
import { sectionGuard } from './core/navigation/hobby-sections.service';
import { Routes } from '@angular/router';
import { Shell } from './layout/shell/shell';
import { authGuard, guestGuard, memberGuard, OPEN, permissionGuard } from './core/auth/guards';

/** Mapa de rutas: ver Documentacion/06-navegacion-y-pantallas.md. */
export const routes: Routes = [
  {
    path: '',
    component: Shell,
    canActivateChild: [memberGuard],
    children: [
      {
        path: '',
        pathMatch: 'full',
        canActivate: [openingGuard],
        loadComponent: () => import('./pages/home/home').then((m) => m.Home),
      },

      // Hobbies (configurados desde administración, Fase 3)
      {
        path: 'explore',
        loadComponent: () => import('./pages/explore/explore').then((m) => m.Explore),
      },
      // Elegir el juego (u otra sección) antes de entrar (ADR-124)
      {
        path: 'h/:hobby/choose',
        loadComponent: () => import('./pages/hobby/section-picker').then((m) => m.SectionPicker),
      },
      {
        path: 'h/:hobby',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/hobby/hobby-home').then((m) => m.HobbyHome),
      },

      // Catálogo (Fase 4)
      {
        path: 'search',
        loadComponent: () => import('./pages/search/search').then((m) => m.Search),
      },
      { path: 'add', redirectTo: 'explore' },
      {
        path: 'h/:hobby/catalog',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/catalog/catalog').then((m) => m.Catalog),
      },
      {
        path: 'h/:hobby/catalog/:type',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/catalog/catalog').then((m) => m.Catalog),
      },
      {
        path: 'h/:hobby/items/new',
        canActivate: [authGuard, sectionGuard],
        loadComponent: () => import('./pages/catalog/item-form').then((m) => m.ItemForm),
      },
      {
        path: 'h/:hobby/items/:id',
        loadComponent: () => import('./pages/catalog/item-detail').then((m) => m.ItemDetail),
      },
      {
        path: 'h/:hobby/items/:id/edit',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/catalog/item-form').then((m) => m.ItemForm),
      },
      {
        path: 'import',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/collection/import-hub').then((m) => m.ImportHub),
      },
      {
        // Solo es de Videojuegos (ADR-321)
        path: 'h/gaming/steam',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/steam/steam-page').then((m) => m.SteamPage),
      },
      { path: 'steam', redirectTo: 'h/gaming/steam' },
      // Colección, wishlist, seguimiento y listas (Fase 5)
      {
        path: 'h/:hobby/collection/import',
        canActivate: [authGuard, sectionGuard],
        loadComponent: () =>
          import('./pages/collection/collection-import').then((m) => m.CollectionImport),
      },
      {
        path: 'h/:hobby/collection',
        canActivate: [authGuard, sectionGuard],
        data: { shelf: 'collection' },
        loadComponent: () => import('./pages/collection/my-shelf').then((m) => m.MyShelf),
      },
      {
        path: 'h/:hobby/wishlist',
        canActivate: [authGuard, sectionGuard],
        data: { shelf: 'wishlist' },
        loadComponent: () => import('./pages/collection/my-shelf').then((m) => m.MyShelf),
      },
      {
        path: 'h/:hobby/lists',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/sets/sets-page').then((m) => m.SetsPage),
      },
      {
        path: 'h/:hobby/lists/:key',
        loadComponent: () => import('./pages/sets/set-detail').then((m) => m.SetDetail),
      },
      // «Mis series» pasó a «Mis sets» (ADR-116) y esa, a «Listas» (ADR-177): los enlaces viejos valen
      { path: 'h/:hobby/series', redirectTo: 'h/:hobby/lists' },
      { path: 'h/:hobby/sets', redirectTo: 'h/:hobby/lists' },
      { path: 'h/:hobby/sets/:key', redirectTo: 'h/:hobby/lists/:key' },
      // Mazos de los juegos de cartas (ADR-250)
      {
        path: 'h/:hobby/decks',
        canActivate: [authGuard, sectionGuard],
        loadComponent: () => import('./pages/decks/decks').then((m) => m.Decks),
      },
      {
        path: 'h/:hobby/decks/:id',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/decks/deck-detail').then((m) => m.DeckDetail),
      },
      {
        path: 'h/:hobby/releases',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/catalog/releases').then((m) => m.Releases),
      },
      {
        path: 'h/:hobby/journal',
        canActivate: [authGuard, sectionGuard],
        loadComponent: () => import('./pages/collection/journal-page').then((m) => m.JournalPage),
      },
      {
        path: 'trades',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/collection/trades').then((m) => m.Trades),
      },
      {
        path: 'loans',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/collection/loans').then((m) => m.Loans),
      },
      {
        path: 'money',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/collection/my-money').then((m) => m.MyMoney),
      },
      {
        path: 'ledger',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/ledger/ledger').then((m) => m.Ledger),
      },
      {
        path: 'ledger/trades',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/ledger/trades-book').then((m) => m.TradesBook),
      },
      {
        path: 'goals',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/profile/goals').then((m) => m.Goals),
      },
      {
        path: 'h/:hobby/tracking',
        canActivate: [authGuard, sectionGuard],
        loadComponent: () =>
          import('./pages/collection/tracking-board').then((m) => m.TrackingBoard),
      },
      {
        path: 'lists',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/collection/my-lists').then((m) => m.MyLists),
      },
      {
        path: 'lists/:id',
        loadComponent: () => import('./pages/collection/list-detail').then((m) => m.ListDetail),
      },
      {
        path: 'onboarding',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/onboarding/onboarding').then((m) => m.Onboarding),
      },
      // Dashboards (Fase 6)
      {
        path: 'dashboards',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/dashboard/my-dashboards').then((m) => m.MyDashboards),
      },
      {
        path: 'dashboards/:id',
        canActivate: [authGuard],
        loadComponent: () =>
          import('./pages/dashboard/dashboard-editor').then((m) => m.DashboardEditor),
      },
      {
        path: 'd/:id',
        loadComponent: () =>
          import('./pages/dashboard/public-dashboard').then((m) => m.PublicDashboard),
      },
      {
        path: 'proposals',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/catalog/my-proposals').then((m) => m.MyProposals),
      },

      // Baja de emails desde el enlace del email (sin sesión)
      {
        path: 'unsubscribe',
        data: OPEN,
        loadComponent: () => import('./pages/settings/unsubscribe').then((m) => m.Unsubscribe),
      },

      // Autenticación (visitante)
      {
        path: 'h/:hobby/scan/history',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/scan/scan-history').then((m) => m.ScanHistory),
      },
      {
        // «live»: la que se esté haciendo ahora con otro dispositivo
        path: 'h/:hobby/scan/history/:id',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/scan/scan-session').then((m) => m.ScanSession),
      },
      {
        path: 'h/:hobby/scan/review',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/scan/card-review').then((m) => m.CardReview),
      },
      {
        path: 'h/:hobby/fair',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/ledger/fair').then((m) => m.Fair),
      },
      {
        path: 'h/:hobby/scan',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/scan/scan').then((m) => m.Scan),
      },
      {
        path: 'changelog',
        loadComponent: () => import('./pages/changelog/changelog').then((m) => m.Changelog),
      },
      {
        path: 'auth/app-callback',
        data: OPEN,
        loadComponent: () => import('./pages/auth/app-callback').then((m) => m.AppCallback),
      },
      {
        path: 'open',
        data: OPEN,
        loadComponent: () => import('./pages/auth/open-app').then((m) => m.OpenApp),
      },
      {
        path: 'auth/callback',
        data: OPEN,
        loadComponent: () => import('./pages/auth/oauth-callback').then((m) => m.OAuthCallback),
      },
      {
        path: 'login',
        data: OPEN,
        canActivate: [guestGuard],
        loadComponent: () => import('./pages/auth/login').then((m) => m.Login),
      },
      {
        path: 'register',
        data: OPEN,
        canActivate: [guestGuard],
        loadComponent: () => import('./pages/auth/register').then((m) => m.Register),
      },
      {
        path: 'verify-email',
        data: OPEN,
        loadComponent: () => import('./pages/auth/verify-email').then((m) => m.VerifyEmail),
      },
      {
        path: 'forgot-password',
        data: OPEN,
        canActivate: [guestGuard],
        loadComponent: () => import('./pages/auth/forgot-password').then((m) => m.ForgotPassword),
      },
      {
        path: 'reset-password',
        data: OPEN,
        loadComponent: () => import('./pages/auth/reset-password').then((m) => m.ResetPassword),
      },

      // Comunidad (Fase 10)
      {
        path: 'communities',
        loadComponent: () => import('./pages/community/communities').then((m) => m.Communities),
      },
      {
        path: 'h/:hobby/community',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/community/communities').then((m) => m.Communities),
      },
      // Noticias (Fase 11)
      {
        path: 'h/:hobby/news',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/news/news').then((m) => m.News),
      },
      {
        path: 'c/:slug',
        loadComponent: () => import('./pages/community/community').then((m) => m.CommunityPage),
      },
      {
        path: 'c/:slug/members',
        loadComponent: () =>
          import('./pages/community/community-members').then((m) => m.CommunityMembers),
      },
      {
        path: 'c/:slug/f/:forumId',
        loadComponent: () => import('./pages/community/forum').then((m) => m.Forum),
      },
      {
        path: 'c/:slug/t/:topicId',
        loadComponent: () => import('./pages/community/topic').then((m) => m.TopicPage),
      },

      // Social (Fase 8)
      {
        path: 'feed',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/social/feed').then((m) => m.Feed),
      },
      {
        path: 'friends',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/social/friends').then((m) => m.Friends),
      },
      {
        path: 'messages',
        canActivate: [authGuard],
        loadChildren: () =>
          import('./pages/messages/messages.routes').then((m) => m.MESSAGES_ROUTES),
      },
      {
        path: 'support',
        canActivate: [authGuard],
        loadChildren: () => import('./pages/support/support.routes').then((m) => m.SUPPORT_ROUTES),
      },
      {
        path: 'notifications',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/social/notifications').then((m) => m.Notifications),
      },
      {
        path: 'activity/:id',
        loadComponent: () => import('./pages/social/activity-detail').then((m) => m.ActivityDetail),
      },

      // Perfil público
      {
        path: 'u/:username/year',
        loadComponent: () => import('./pages/profile/year-review').then((m) => m.YearReview),
      },
      {
        path: 'u/:username/year/:year',
        loadComponent: () => import('./pages/profile/year-review').then((m) => m.YearReview),
      },
      {
        path: 'u/:username/stats',
        loadComponent: () => import('./pages/profile/user-stats').then((m) => m.UserStats),
      },
      // Tiendas (Fase 19, ADR-076)
      {
        path: 's/:slug',
        loadComponent: () => import('./pages/shop/shop-pages').then((m) => m.ShopPublic),
      },
      {
        path: 'shop/new',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/shop-form').then((m) => m.ShopForm),
      },
      {
        path: 'shop/:slug',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/shop-pages').then((m) => m.ShopDashboard),
      },
      {
        path: 'shop/:slug/profile',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/shop-form').then((m) => m.ShopForm),
      },
      {
        path: 'shops',
        loadComponent: () => import('./pages/shop/shops-directory').then((m) => m.ShopsDirectory),
      },
      {
        path: 'shop/:slug/events',
        canActivate: [authGuard],
        loadComponent: () =>
          import('./pages/shop/shop-events-admin').then((m) => m.ShopEventsAdmin),
      },
      {
        path: 'shop/:slug/raffles',
        canActivate: [authGuard],
        data: { hosted: true },
        loadComponent: () => import('./pages/raffles/raffle-manager').then((m) => m.RaffleManager),
      },
      {
        path: 'shop/:slug/stats',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/shop-stats').then((m) => m.ShopStats),
      },
      {
        path: 'shop/:slug/ledger',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/ledger/ledger').then((m) => m.Ledger),
      },
      {
        path: 'shop/:slug/ledger/trades',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/ledger/trades-book').then((m) => m.TradesBook),
      },
      {
        path: 'reservations',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/reservations').then((m) => m.MyReservations),
      },
      {
        path: 'reservations/:id',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/reservations').then((m) => m.ReservationDetail),
      },
      {
        path: 'shop/:slug/reservations',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/reservations').then((m) => m.ShopReservations),
      },
      {
        path: 'shops/pro',
        loadComponent: () => import('./pages/shop/shop-extras').then((m) => m.ShopPro),
      },
      {
        path: 'shop/:slug/products',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/shop-products').then((m) => m.ShopProducts),
      },
      {
        path: 'shop/:slug/team',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/shop/shop-pages').then((m) => m.ShopTeam),
      },
      {
        path: 'u/:username',
        loadComponent: () => import('./pages/profile/public-profile').then((m) => m.PublicProfile),
      },

      {
        path: 'raffles',
        loadComponent: () => import('./pages/raffles/raffles').then((m) => m.Raffles),
      },
      {
        path: 'raffles/mine',
        data: { hosted: true },
        loadComponent: () => import('./pages/raffles/raffle-manager').then((m) => m.RaffleManager),
      },

      // Ajustes
      {
        path: 'settings',
        canActivate: [authGuard],
        loadChildren: () =>
          import('./pages/settings/settings.routes').then((m) => m.SETTINGS_ROUTES),
      },

      // Administración
      {
        path: 'admin',
        canActivate: [permissionGuard('admin.access')],
        loadChildren: () => import('./pages/admin/admin.routes').then((m) => m.ADMIN_ROUTES),
      },

      {
        path: 'contact',
        data: OPEN,
        loadComponent: () => import('./pages/support/contact').then((m) => m.Contact),
      },

      // Legal
      {
        path: 'legal/:doc',
        data: OPEN,
        loadComponent: () => import('./pages/legal/legal').then((m) => m.Legal),
      },

      // Marketplace (Fase 15)
      {
        path: 'marketplace',
        loadComponent: () => import('./pages/marketplace/marketplace').then((m) => m.Marketplace),
      },
      {
        path: 'h/:hobby/marketplace',
        canActivate: [sectionGuard],
        loadComponent: () => import('./pages/marketplace/marketplace').then((m) => m.Marketplace),
      },
      {
        path: 'marketplace/me',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/marketplace/my-market').then((m) => m.MyMarket),
      },
      {
        path: 'marketplace/sell',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/marketplace/sell').then((m) => m.Sell),
      },
      {
        path: 'marketplace/transactions/:id',
        canActivate: [authGuard],
        loadComponent: () =>
          import('./pages/marketplace/transaction').then((m) => m.TransactionPage),
      },
      {
        path: 'marketplace/:id/edit',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/marketplace/sell').then((m) => m.Sell),
      },
      {
        path: 'marketplace/:id',
        loadComponent: () => import('./pages/marketplace/listing').then((m) => m.ListingPage),
      },
      {
        path: 'u/:username/feedback',
        loadComponent: () => import('./pages/marketplace/feedback').then((m) => m.FeedbackPage),
      },

      // Premium (Fase 14)
      {
        path: 'premium',
        loadComponent: () => import('./pages/premium/premium').then((m) => m.Premium),
      },
      {
        path: 'forbidden',
        loadComponent: () => import('./pages/not-found/not-found').then((m) => m.NotFound),
        data: { kind: 'forbidden' },
      },
      {
        path: 'upgrade',
        loadComponent: () => import('./pages/not-found/not-found').then((m) => m.NotFound),
        data: { kind: 'upgrade' },
      },
      {
        path: '**',
        loadComponent: () => import('./pages/not-found/not-found').then((m) => m.NotFound),
      },
    ],
  },
];
