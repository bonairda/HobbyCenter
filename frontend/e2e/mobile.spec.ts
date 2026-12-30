import { expect, Page, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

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
    // Un importe, siempre en una línea: ni el símbolo solo abajo ni la cifra partida (ADR-370)
    const texts = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    const range = document.createRange();
    for (let n = texts.nextNode(); n; n = texts.nextNode()) {
      for (const m of n.textContent!.matchAll(/[\d.,]+\s?[€$£]/g)) {
        range.setStart(n, m.index);
        range.setEnd(n, m.index + m[0].length);
        const tops = [...range.getClientRects()].filter((r) => r.width).map((r) => r.top);
        if (Math.max(...tops) - Math.min(...tops) > 4) out.push(`importe partido: ${m[0]}`);
      }
    }
    // Iconos aplastados y campos reducidos a una rendija por falta de sitio en su fila
    for (const icon of document.querySelectorAll<HTMLElement>('.mat-icon')) {
      if (icon.clientWidth && icon.scrollWidth > icon.clientWidth + 1) {
        out.push(`icono cortado: ${icon.textContent?.trim()}`);
      }
    }
    // El icono o el texto de un botón, fuera de su borde (ADR-291)
    for (const button of document.querySelectorAll<HTMLElement>('main .mdc-button')) {
      const box = button.getBoundingClientRect();
      for (const part of button.querySelectorAll<HTMLElement>('.mdc-button__label, .mat-icon')) {
        const r = part.getBoundingClientRect();
        if (r.width < 3 || !box.width) continue;
        if (r.left < box.left - 1 || r.right > box.right + 1 || r.bottom > box.bottom + 1) {
          out.push(`se sale del botón: ${button.innerText.trim()}`);
          break;
        }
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

/**
 * La barra de abajo no cambia de una pantalla a otra (ADR-228): cinco botones, en el mismo sitio y
 * del mismo tamaño. Solo se esconde escaneando.
 */
async function bottomBar(page: Page): Promise<string> {
  return page.evaluate(() => {
    if (document.documentElement.classList.contains('hc-scanning')) return 'escaneando';
    const buttons = [...(document.querySelector('.shell__bottom-nav')?.children ?? [])];
    const place = (e: Element) => {
      const r = e.getBoundingClientRect();
      return `${Math.round(r.x)},${Math.round(r.y)} ${Math.round(r.width)}x${Math.round(r.height)}`;
    };
    const icon = document.querySelector('.shell__bottom-nav > :nth-child(3).main mat-icon');
    const cut = buttons.filter((b) => {
      const text = b.querySelector('span');
      return !text || text.scrollWidth > text.clientWidth + 1;
    });
    return [...buttons, ...(icon ? [icon] : [])].map(place).join(' | ') + ` cortados ${cut.length}`;
  });
}

test('móvil: las pantallas principales caben a lo ancho', async ({ page, request }) => {
  test.setTimeout(120_000);
  await page.setViewportSize({ width: 320, height: 780 });
  await login(page, await registerVerified(request));
  let bar: string | undefined;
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
    '/h/tcg/scan/history?section=MAGIC',
    '/h/tcg/scan/history/live?section=MAGIC',
    '/h/gaming/lists?tab=explore',
    `/h/gaming/lists/series:${ITEM_ID}`,
    '/marketplace',
    '/marketplace/sell',
    '/settings/profile',
    '/settings/security',
    '/settings/appearance',
    '/notifications',
    '/communities',
    '/h/tcg/decks?section=MAGIC',
    '/feed',
    '/raffles',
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
    const now = await bottomBar(page);
    bar ??= now;
    if (now !== 'escaneando') expect(now, `barra de abajo en ${url}`).toBe(bar);
  }
});

test.describe('con datos simulados', () => {
  // El service worker respondería antes que la simulación
  test.use({ serviceWorkers: 'block' });

  test('móvil: Steam vinculado, con sus botones enteros', async ({ page, request }) => {
    await page.setViewportSize({ width: 448, height: 998 });
    await login(page, await registerVerified(request));
    await page.route('**/api/v1/me/steam', (r) =>
      r.fulfill({
        json: {
          autoAdd: false,
          autoStatus: true,
          enabled: true,
          linked: true,
          syncing: false,
          phaseDone: 0,
          phaseTotal: 0,
          name: 'jugador',
          lastSyncAt: '2026-12-24T12:51:00Z',
        },
      }),
    );
    await page.goto('/steam');
    await expect(page.getByRole('button', { name: 'Desvincular' })).toBeInViewport({ ratio: 1 });
    expect(await overflow(page)).toEqual([]);
    await page.setViewportSize({ width: 320, height: 780 });
    expect(await overflow(page)).toEqual([]);
  });
});

test('el equipo puede ver la web como un usuario', async ({ page }) => {
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  await login(page, { email, username: '' });
  await page.goto('/admin');
  await expect(page.locator('main h1').first()).toBeVisible();
  const avatar = page.getByRole('button', { name: 'Menú de usuario' });
  // La página se recarga: cortarla antes de renovar la sesión la perdería. No vale «networkidle»:
  // los avisos dejan una conexión abierta
  const renewed = () =>
    page.waitForResponse((r) => r.url().endsWith('/auth/refresh')).then((r) => r.finished());
  await avatar.click();
  await Promise.all([renewed(), page.getByRole('menuitem', { name: 'Ver como usuario' }).click()]);
  await expect(page).toHaveURL(/\/$/);
  await expect(page.locator('main h1').first()).toBeVisible();
  await page.goto('/admin');
  await expect(page).toHaveURL(/forbidden/);
  await avatar.click();
  await Promise.all([
    renewed(),
    page.getByRole('menuitem', { name: 'Volver a administrador' }).click(),
  ]);
  await page.goto('/admin');
  await expect(page).toHaveURL(/\/admin/);
  await expect(page.locator('main h1').first()).toBeVisible();
});

test('móvil: la administración cabe a lo ancho', async ({ page }) => {
  test.setTimeout(120_000);
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  await page.setViewportSize({ width: 448, height: 998 });
  await login(page, { email, username: '' });
  let bar: string | undefined;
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
    const now = await bottomBar(page);
    bar ??= now;
    if (now !== 'escaneando') expect(now, `barra de abajo en ${url}`).toBe(bar);
  }
});

test('móvil: el botón del centro abre lo rápido, y dentro de un hobby solo lo suyo', async ({
  page,
  request,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  const me = await registerVerified(request);
  await login(page, me);
  const bar = page.locator('.shell__bottom-nav');
  const center = bar.locator('> :nth-child(3)');
  await page.goto('/settings');
  await expect(bar.locator('> *')).toHaveCount(5);
  await center.click();
  const menu = page.getByRole('menu');
  await expect(menu.getByRole('menuitem', { name: 'Explorar' })).toBeInViewport({ ratio: 1 });
  await expect(menu.getByRole('menuitem').first()).toBeInViewport({ ratio: 1 });
  await page.screenshot({ path: 'test-results/bar-quick.png' });
  await menu.getByRole('menuitem', { name: 'Videojuegos' }).click();
  await expect(page).toHaveURL(/\/h\/gaming/);
  await expect(center).toHaveAccessibleName('Menú de Videojuegos');
  await center.click();
  // Lo del hobby y nada de los demás (ADR-236)
  await expect(menu.getByRole('menuitem', { name: 'Mi colección' })).toBeInViewport({ ratio: 1 });
  for (const link of await menu.getByRole('menuitem').all()) {
    await expect(link).toHaveAttribute('href', /^\/h\/gaming/);
  }
  // El catálogo es «Buscar», en la barra (ADR-322)
  await expect(menu.getByRole('menuitem', { name: 'Catálogo' })).toHaveCount(0);
  await page.screenshot({ path: 'test-results/bar-hobby.png' });
  await menu.getByRole('menuitem', { name: 'Mi colección' }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/collection/);
  // Eligiendo el juego, los juegos; dentro de uno, sus secciones en el orden del menú (ADR-317)
  await page.goto('/h/tcg/choose');
  await expect(center).toHaveAccessibleName(/^Menú de Juegos de cartas/);
  await center.click();
  await menu.getByRole('menuitem', { name: /Magic/ }).click();
  await expect(page).toHaveURL(/\/h\/tcg\?section=MAGIC/);
  await center.click();
  const nav = await (
    await request.get('/api/v1/me/navigation', {
      headers: { ...(await memberHeaders(request, me)), 'Accept-Language': 'es' },
    })
  ).json();
  const cards = nav.hobbies.find((h: { slug: string }) => h.slug === 'tcg');
  const wanted = cards.items
    .map((i: { label: string }) => i.label)
    .filter((l: string) => !['Inicio', 'Inicio del hobby', 'Catálogo'].includes(l));
  await expect(menu.locator('.arc').getByRole('menuitem')).toContainText(wanted.slice(0, 3));
  await expect(menu.getByRole('menuitem', { name: 'Modo feria' })).toBeInViewport({ ratio: 1 });
  await page.screenshot({ path: 'test-results/bar-cards.png' });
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
