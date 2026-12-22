import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * En un móvil (320 px, el más estrecho habitual) nada se sale por los lados (ADR-115): si una pantalla se desplaza en horizontal es que
 * algo no cabe. Se mira la página y la zona de contenido, que es la que se desplaza.
 */
const ITEM_ID = process.env['E2E_ITEM_ID']!;

async function overflow(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const out: string[] = [];
    const doc = document.documentElement;
    if (doc.scrollWidth > window.innerWidth + 1) out.push(`página ${doc.scrollWidth}px`);
    const content = document.querySelector<HTMLElement>('.mat-sidenav-content');
    if (content && content.scrollWidth > content.clientWidth + 1) {
      out.push(`contenido ${content.scrollWidth}px de ${content.clientWidth}px`);
    }
    // Iconos aplastados y campos reducidos a una rendija por falta de sitio en su fila
    for (const icon of document.querySelectorAll<HTMLElement>('.mat-icon')) {
      if (icon.clientWidth && icon.scrollWidth > icon.clientWidth + 1) {
        out.push(`icono cortado: ${icon.textContent?.trim()}`);
      }
    }
    for (const field of document.querySelectorAll<HTMLElement>('.mat-mdc-form-field')) {
      if (field.clientWidth && field.clientWidth < 80) {
        out.push(`campo de ${field.clientWidth}px: ${field.textContent?.trim()}`);
      }
    }
    return out;
  });
}

test('móvil: las pantallas principales caben a lo ancho', async ({ page, request }) => {
  test.setTimeout(120_000);
  await page.setViewportSize({ width: 320, height: 780 });
  await login(page, await registerVerified(request));
  for (const url of [
    '/',
    '/explore',
    '/h/gaming',
    '/h/anime-manga',
    '/h/gaming/catalog',
    '/h/tcg/choose',
    `/h/gaming/items/${ITEM_ID}`,
    '/h/gaming/collection',
    '/h/tcg/scan?section=MAGIC',
    '/h/tcg/fair?section=MAGIC',
    '/h/tcg/scan/review?section=MAGIC',
    '/h/gaming/lists?tab=explore',
    `/h/gaming/lists/series:${ITEM_ID}`,
    '/marketplace',
    '/marketplace/sell',
    '/settings/profile',
    '/settings/security',
    '/settings/appearance',
    '/notifications',
    '/communities',
    '/feed',
    '/shops',
    '/friends',
    '/messages',
    '/steam',
    '/import',
    '/lists',
    '/money',
    '/ledger',
    '/ledger/trades',
    '/settings/record',
    '/money?period=WEEK',
    '/support',
    '/support/new?kind=BUG',
    '/settings/notifications',
  ]) {
    await page.goto(url);
    await expect(page.locator('main h1').first()).toBeVisible();
    await page.waitForTimeout(1000);
    expect(await overflow(page), url).toEqual([]);
  }
});

test('móvil: la administración cabe a lo ancho', async ({ page }) => {
  test.setTimeout(120_000);
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  await page.setViewportSize({ width: 448, height: 998 });
  await login(page, { email, username: '' });
  for (const url of [
    '/admin',
    '/admin/setup',
    '/admin/integrations',
    '/admin/ai',
    '/admin/billing',
    '/admin/users',
    '/admin/support',
    '/admin/items',
    '/admin/settings',
    '/h/gaming/catalog',
    '/h/tcg/choose',
  ]) {
    await page.goto(url);
    await expect(page.locator('main h1').first()).toBeVisible();
    await page.waitForTimeout(1000);
    expect(await overflow(page), url).toEqual([]);
  }
});

test('móvil: la página llega hasta los bordes y respeta las barras del sistema', async ({
  page,
  request,
}) => {
  await page.setViewportSize({ width: 448, height: 998 });
  const cdp = await page.context().newCDPSession(page);
  await cdp.send('Emulation.setSafeAreaInsetsOverride', { insets: { top: 48, bottom: 24 } });
  await login(page, await registerVerified(request));
  await page.goto('/');
  const nav = page.locator('.shell__bottom-nav');
  await expect(nav).toBeVisible();
  // La barra inferior flota sobre la franja de los gestos, separada 8 px (ADR-170)
  const bar = (await nav.boundingBox())!;
  expect(Math.round(bar.y + bar.height)).toBe(998 - 24 - 8);
  expect(Math.round(bar.height)).toBe(66);
  const last = (await nav.locator('a').first().boundingBox())!;
  expect(last.y + last.height).toBeLessThanOrEqual(998 - 24);
  // La barra superior empieza bajo la de estado
  const top = (await page.locator('.shell__toolbar').boundingBox())!;
  expect(Math.round(top.y)).toBe(48);
  await expect(page.locator('html')).toHaveClass(/icons-ready/);
  await page.screenshot({ path: 'test-results/mobile-safe-area.png' });
});
