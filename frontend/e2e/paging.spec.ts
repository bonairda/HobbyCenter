import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

// Las respuestas de noticias se simulan: el service worker se las saltaría
test.use({ serviceWorkers: 'block' });

const PAGES = 3;

async function mockNews(page: Page): Promise<void> {
  await page.route('**/api/v1/news?*', (route) => {
    const n = Number(new URL(route.request().url()).searchParams.get('page') ?? 0);
    const content = Array.from({ length: 20 }, (_, i) => ({
      id: `0190a000-0000-7000-8000-0000000${n}00${String(i).padStart(2, '0')}`,
      hobby: 'tcg',
      language: 'es',
      publishedAt: '2026-12-20T10:00:00Z',
      source: 'Centro Pokémon',
      title: `Noticia ${n + 1}-${i}`,
      summary: 'Resumen de la noticia.',
      url: `https://example.com/${n}/${i}`,
      items: [],
    }));
    return route.fulfill({
      json: { content, page: n, size: 20, totalElements: PAGES * 20, totalPages: PAGES },
    });
  });
}

/** ADR-344: al pasar de página se empieza arriba del todo, también en el móvil. */
for (const [name, width, height] of [
  ['móvil', 390, 844],
  ['escritorio', 1280, 800],
] as const) {
  test(`pasar de página sube arriba del todo (${name})`, async ({ page, request }) => {
    await page.setViewportSize({ width, height });
    await login(page, await registerVerified(request));
    await mockNews(page);
    await page.goto('/h/gaming/news');
    const scroller = page.locator('.shell__content');
    for (const [button, shown] of [
      ['Siguiente', '2 / 3'],
      ['Siguiente', '3 / 3'],
      ['Anterior', '2 / 3'],
    ]) {
      await page.getByRole('button', { name: button }).scrollIntoViewIfNeeded();
      expect(await scroller.evaluate((e) => e.scrollTop)).toBeGreaterThan(200);
      await page.getByRole('button', { name: button }).click();
      await expect(page.locator('hc-pager')).toContainText(shown);
      await expect.poll(() => scroller.evaluate((e) => e.scrollTop)).toBe(0);
    }
  });
}
