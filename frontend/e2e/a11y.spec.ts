import AxeBuilder from '@axe-core/playwright';
import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * Accesibilidad de los flujos principales (Fase 22): axe-core con las reglas WCAG 2.1 A y AA en
 * cada pantalla, sin fallos graves ni críticos. Lo que axe no ve (teclado, foco) se prueba aparte.
 */
const ITEM_ID = process.env['E2E_ITEM_ID']!;

async function expectAccessible(page: Page, name: string): Promise<void> {
  // Las animaciones de entrada no cuentan para el contraste
  await page.waitForTimeout(400);
  const result = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  const serious = result.violations.filter(
    (v) => v.impact === 'serious' || v.impact === 'critical',
  );
  const report = serious.map(
    (v) =>
      `${v.id} (${v.impact}): ${v.help}\n` +
      v.nodes
        .slice(0, 5)
        .map((n) => `    ${n.target.join(' ')} — ${n.failureSummary?.split('\n').join(' ')}`)
        .join('\n'),
  );
  expect(report, `${name}\n${report.join('\n')}`).toEqual([]);
}

const PUBLIC_PAGES: [string, string][] = [
  ['entrar', '/login'],
  ['registro', '/register'],
  ['contraseña olvidada', '/forgot-password'],
  ['privacidad', '/legal/privacy'],
  ['contacto', '/contact'],
];

const MEMBER_PAGES: [string, string][] = [
  ['explorar', '/explore'],
  ['catálogo', '/h/gaming/catalog'],
  ['elegir juego de cartas', '/h/tcg/choose'],
  ['ficha de item', `/h/gaming/items/${ITEM_ID}`],
  ['búsqueda', '/search?q=Juego'],
  ['comunidades', '/communities'],
  ['comunidades de un hobby', '/h/gaming/community'],
  ['vender', '/marketplace/sell'],
  ['mercado', '/marketplace'],
  ['tiendas', '/shops'],
];

for (const [name, url] of PUBLIC_PAGES) {
  test(`accesibilidad: ${name}`, async ({ page }) => {
    await page.goto(url);
    await expect(page.locator('main')).toBeVisible();
    await expectAccessible(page, name);
  });
}

for (const [name, url] of MEMBER_PAGES) {
  test(`accesibilidad: ${name}`, async ({ page, request }) => {
    await login(page, await registerVerified(request));
    await page.goto(url);
    await expect(page.locator('main')).toBeVisible();
    await expectAccessible(page, name);
  });
}

test('accesibilidad: pantallas con sesión', async ({ page, request }) => {
  test.setTimeout(90_000);
  const account = await registerVerified(request);
  await login(page, account);
  for (const [name, url] of [
    ['inicio con sesión', '/'],
    ['onboarding', '/onboarding'],
    ['mi colección', '/h/gaming/collection'],
    ['escanear cartas', '/h/tcg/scan?section=MAGIC'],
    ['modo feria', '/h/tcg/fair?section=MAGIC'],
    ['revisar lo escaneado', '/h/tcg/scan/review?section=MAGIC'],
    ['historial de escaneos', '/h/tcg/scan/history?section=MAGIC'],
    ['escanear con el móvil', '/h/tcg/scan/history/live?section=MAGIC'],
    ['listas', '/h/gaming/lists'],
    ['explorar listas', '/h/gaming/lists?tab=explore'],
    ['una expansión', `/h/gaming/lists/series:${ITEM_ID}`],
    ['mazos', '/h/tcg/decks?section=MAGIC'],
    ['diario', '/h/gaming/journal'],
    ['mis retos', '/goals'],
    ['gastos y valor', '/money'],
    ['compras y ventas', '/ledger'],
    ['intercambios apuntados', '/ledger/trades'],
    ['ajustes al apuntar', '/settings/record'],
    ['lanzamientos', '/h/gaming/releases'],
    ['intercambios', '/trades'],
    ['préstamos', '/loans'],
    ['notificaciones', '/notifications'],
    ['ajustes de notificaciones', '/settings/notifications'],
    ['ajustes de perfil', '/settings/profile'],
    ['importar colección', '/h/gaming/collection/import'],
    ['importar', '/import'],
    ['importar, con algo elegido', '/import?hobby=gaming&from=steam'],
    ['inicio de un hobby', '/h/gaming'],
    ['mensajes', '/messages'],
    ['ayuda', '/support'],
    ['nueva solicitud', '/support/new?kind=BUG'],
    ['ajustes de seguridad', '/settings/security'],
  ] as const) {
    await page.goto(url);
    await expect(page.locator('main')).toBeVisible();
    await expectAccessible(page, name);
  }
});

test('accesibilidad: se navega con el teclado y hay enlace para saltar al contenido', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/');
  await expect(page.locator('main')).toBeVisible();
  await page.keyboard.press('Tab');
  const skip = page.getByRole('link', { name: 'Saltar al contenido' });
  await expect(skip).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('main')).toBeFocused();
  // El buscador se abre con «/» desde cualquier sitio
  await page.keyboard.press('/');
  await expect(page.getByRole('search').getByRole('combobox')).toBeFocused();
});

test('accesibilidad: panel de administración', async ({ page }) => {
  test.setTimeout(180_000);
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  await login(page, { email, username: '' });
  const pages = [
    '/admin',
    '/admin/items',
    '/admin/items/pending',
    '/admin/catalog-quality?hobby=gaming',
    '/admin/import?hobby=gaming',
    '/admin/integrations',
    '/admin/reports',
    '/admin/disputes',
    '/admin/support',
    '/admin/shops',
    '/admin/users',
    '/admin/roles',
    '/admin/announcements',
    '/admin/broadcasts',
    '/admin/raffles',
    '/admin/notifications',
    '/admin/news-sources',
    '/admin/releases',
    '/admin/achievements',
    '/admin/hobbies',
    '/admin/navigation',
    '/admin/widgets',
    '/admin/ai',
    '/admin/billing',
    '/admin/settings',
    '/admin/audit',
    '/admin/performance',
  ];
  const failures: string[] = [];
  for (const url of pages) {
    await page.goto(url);
    await expect(page.locator('main')).toBeVisible();
    await page.waitForTimeout(500);
    const result = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      .analyze();
    for (const v of result.violations.filter(
      (x) => x.impact === 'serious' || x.impact === 'critical',
    )) {
      failures.push(
        `${url} · ${v.id} (${v.impact}): ` +
          v.nodes
            .slice(0, 3)
            .map((n) => n.target.join(' '))
            .join(' | '),
      );
    }
  }
  expect(failures, failures.join('\n')).toEqual([]);
});

/** Fase 25 (ADR-098): cada tema de color, también con alto contraste, pasa la misma prueba. */
const LOOKS = ['VIVID', 'CALM', 'PASTEL', 'RETRO', 'DEEP'].flatMap((theme) => [
  [theme, 'NORMAL', 'AZURE'],
  [theme, 'HIGH', 'AZURE'],
]);
// Los que cambian los fondos, también con otros colores principales (ADR-269)
for (const theme of ['PASTEL', 'RETRO', 'DEEP'])
  LOOKS.push([theme, 'NORMAL', 'ORANGE'], [theme, 'NORMAL', 'VIOLET']);
for (const [theme, contrast, accent] of LOOKS) {
  test(`accesibilidad: tema ${theme}, ${accent}, con contraste ${contrast}`, async ({ page }) => {
    await page.addInitScript(
      ([t, c, a]) =>
        localStorage.setItem('hc.appearance', JSON.stringify({ theme: t, contrast: c, accent: a })),
      [theme, contrast, accent],
    );
    for (const url of ['/', '/h/gaming/catalog', `/h/gaming/items/${ITEM_ID}`]) {
      await page.goto(url);
      await expect(page.locator('main')).toBeVisible();
      await expect(page.locator('html')).toHaveClass(new RegExp(`theme-${theme.toLowerCase()}`));
      await expectAccessible(page, `${theme}/${contrast} ${url}`);
    }
  });
}
