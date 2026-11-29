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
  ['inicio', '/'],
  ['explorar', '/explore'],
  ['entrar', '/login'],
  ['registro', '/register'],
  ['catálogo', '/h/gaming/catalog'],
  ['ficha de item', `/h/gaming/items/${ITEM_ID}`],
  ['búsqueda', '/search?q=Juego'],
  ['comunidades', '/communities'],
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

test('accesibilidad: pantallas con sesión', async ({ page, request }) => {
  test.setTimeout(90_000);
  const account = await registerVerified(request);
  await login(page, account);
  for (const [name, url] of [
    ['inicio con sesión', '/'],
    ['onboarding', '/onboarding'],
    ['mi colección', '/h/gaming/collection'],
    ['notificaciones', '/notifications'],
    ['ajustes de notificaciones', '/settings/notifications'],
    ['ajustes de perfil', '/settings/profile'],
  ] as const) {
    await page.goto(url);
    await expect(page.locator('main')).toBeVisible();
    await expectAccessible(page, name);
  }
});

test('accesibilidad: se navega con el teclado y hay enlace para saltar al contenido', async ({
  page,
}) => {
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
