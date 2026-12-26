import { APIRequestContext, expect, Page, test } from '@playwright/test';
import { Account, login, PASSWORD, registerVerified } from './support';

/**
 * Recorrido de humo (ADR-109): abre las pantallas principales con sesión, sin sesión y como
 * administración, y falla si alguna lanza una excepción, devuelve un 5xx o un 4xx inesperado. Así
 * se encontraron el 401 de cada visita anónima y el 403 de las estadísticas de tienda.
 */
const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ADMIN = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

async function token(
  request: APIRequestContext,
  email: string,
): Promise<{ Authorization: string }> {
  const r = await request.post('/api/v1/auth/login', {
    data: { identifier: email, password: PASSWORD },
  });
  return { Authorization: 'Bearer ' + (await r.json()).accessToken };
}

/** El primer intento de renovar la sesión de un navegador nuevo responde 401: es lo esperado. */
function expected(status: number, url: string): boolean {
  return status === 401 && url.includes('/api/v1/auth/refresh');
}

async function walk(page: Page, urls: string[]): Promise<string[]> {
  const problems: string[] = [];
  let current = '';
  page.on('pageerror', (e) => problems.push(`${current} · excepción · ${e.message}`));
  page.on('response', (r) => {
    const url = r.url();
    if (url.includes('/api/') && r.status() >= 400 && !expected(r.status(), url)) {
      problems.push(`${current} · ${r.status()} ${r.request().method()} ${new URL(url).pathname}`);
    }
  });
  for (const url of urls) {
    current = url;
    await page.goto(url);
    await expect(page.locator('main')).toBeVisible();
    await page.waitForTimeout(1200);
  }
  return problems;
}

test('recorrido de humo: sin errores en las pantallas principales', async ({
  browser,
  request,
}) => {
  test.setTimeout(240_000);
  const me: Account = await registerVerified(request);
  const auth = await token(request, me.email);
  await request.put(`/api/v1/me/items/${ITEM_ID}`, { headers: auth, data: { inCollection: true } });
  const shop = await (
    await request.post('/api/v1/shops', { headers: auth, data: { name: 'Humo ' + me.username } })
  ).json();
  const community = await (
    await request.post('/api/v1/communities', {
      headers: auth,
      data: { name: 'Humo ' + me.username, visibility: 'PUBLIC' },
    })
  ).json();

  const user = await browser.newPage();
  await login(user, me);
  const problems = await walk(user, [
    '/',
    '/explore',
    '/search?q=Juego',
    '/h/gaming',
    '/h/anime-manga',
    '/h/gaming/catalog',
    '/h/tcg/choose',
    `/h/gaming/items/${ITEM_ID}`,
    '/h/gaming/collection',
    '/h/gaming/wishlist',
    '/h/gaming/lists',
    '/h/gaming/lists?tab=explore',
    `/h/gaming/lists/series:${ITEM_ID}`,
    '/h/gaming/releases',
    '/h/tcg/decks?section=MAGIC',
    '/h/gaming/journal',
    '/h/gaming/tracking',
    '/h/anime-manga/collection/import',
    '/trades',
    '/loans',
    '/goals',
    '/raffles',
    '/money',
    '/ledger',
    '/ledger/trades',
    '/settings/record',
    '/lists',
    '/communities',
    `/c/${community.slug}`,
    '/friends',
    '/messages',
    '/steam',
    '/import',
    '/support',
    '/support/new',
    '/notifications',
    `/u/${me.username}`,
    `/u/${me.username}/stats`,
    `/u/${me.username}/year`,
    '/shops',
    `/s/${shop.slug}`,
    `/shop/${shop.slug}`,
    `/shop/${shop.slug}/products`,
    `/shop/${shop.slug}/stats`,
    `/shop/${shop.slug}/ledger`,
    `/shop/${shop.slug}/ledger/trades`,
    '/reservations',
    '/marketplace',
    '/marketplace/me',
    '/settings/profile',
    '/settings/security',
    '/settings/appearance',
    '/settings/notifications',
  ]);
  await user.close();

  const anon = await browser.newPage();
  problems.push(
    ...(await walk(anon, [
      '/',
      '/login',
      '/register',
      '/forgot-password',
      '/legal/privacy',
      '/contact',
    ])),
  );
  await anon.close();

  const admin = await browser.newPage();
  await login(admin, { email: ADMIN, username: '' } as Account);
  problems.push(
    ...(await walk(admin, [
      '/admin',
      '/admin/setup',
      '/admin/items',
      '/admin/reports',
      '/admin/support',
      '/admin/users',
      '/admin/shops',
      '/admin/settings',
    ])),
  );
  await admin.close();

  expect(problems).toEqual([]);
});
