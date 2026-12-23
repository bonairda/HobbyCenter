import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

// Las respuestas de noticias se simulan: el service worker se las saltaría
test.use({ serviceWorkers: 'block' });

const LONG =
  'Final Challenge Pokémon Day 30: todo lo que se sabe del último reto, con sus fechas, premios y cómo participar desde casa';
const news = [1, 2, 3, 4, 5].map((n) => ({
  id: `0190a000-0000-7000-8000-00000000000${n}`,
  hobby: 'tcg',
  language: 'es',
  publishedAt: '2026-12-20T10:00:00Z',
  source: 'Centro Pokémon',
  title: n === 1 ? LONG : `Noticia ${n}`,
  summary: 'Resumen de la noticia.',
  url: 'https://example.com/' + n,
  items:
    n === 1
      ? ['a', 'b', 'c'].map((x) => ({
          id: `0190a000-0000-7000-8000-0000000000a${x}`,
          title: 'Charizard',
          hobby: 'tcg',
        }))
      : [],
}));

/** ADR-275: portada con los titulares al lado y una sola etiqueta por nombre. */
test('noticias: portada, titulares al lado y sin etiquetas repetidas', async ({
  page,
  request,
}) => {
  await page.route('**/api/v1/news?*', (r) =>
    r.fulfill({ json: { content: news, page: 0, size: 20, totalElements: 5, totalPages: 1 } }),
  );
  await page.setViewportSize({ width: 1440, height: 900 });
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/news');
  const cards = page.locator('hc-news-card');
  await expect(cards).toHaveCount(5);
  await expect(page.getByRole('link', { name: /Charizard/ })).toHaveCount(1);
  const [first, second] = [await cards.nth(0).boundingBox(), await cards.nth(1).boundingBox()];
  expect(second!.y).toBe(first!.y);
  expect(second!.x).toBeGreaterThan(first!.x);
  // La primera es la portada (ADR-275): más grande que un titular
  expect(first!.width).toBeGreaterThan(second!.width * 1.5);
  await page.screenshot({ path: 'test-results/news.png' });
});

/** El título de una noticia no se corta nunca, tampoco en un widget bajo. */
test('noticias en el dashboard: el título sale entero', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const { id } = await (
    await request.post('/api/v1/me/dashboards', { headers, data: { name: 'Noticias' } })
  ).json();
  const saved = await request.put('/api/v1/me/dashboards/' + id, {
    headers,
    data: {
      name: 'Noticias',
      visibility: 'PRIVATE',
      widgets: [
        { widget: 'NEWS', w: 6, h: 2, config: {} },
        { widget: 'NEWS', w: 6, h: 1, config: {} },
        { widget: 'NEWS', w: 4, h: 3, config: {} },
      ],
    },
  });
  expect(saved.ok(), await saved.text()).toBe(true);
  await page.route('**/widgets/*/data*', async (r) => {
    const real = await r.fetch();
    await r.fulfill({ response: real, json: { ...(await real.json()), news } });
  });
  await login(page, me);
  await page.goto('/d/' + id);
  const titles = page.locator('hc-widget-body strong', { hasText: 'Final Challenge' });
  await expect(titles).toHaveCount(3);
  for (const t of await titles.all()) {
    expect(await t.evaluate((e) => e.scrollWidth <= e.clientWidth + 1)).toBe(true);
    expect(await t.evaluate((e) => getComputedStyle(e).whiteSpace)).toBe('normal');
  }
  await page.screenshot({ path: 'test-results/news-dashboard.png', fullPage: true });
});

/** ADR-274: la primera a lo grande, el resto en titulares; una imagen rota no deja hueco. */
test('noticias en el dashboard: portada y titulares', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const { id } = await (
    await request.post('/api/v1/me/dashboards', { headers, data: { name: 'Portada' } })
  ).json();
  await request.put('/api/v1/me/dashboards/' + id, {
    headers,
    data: {
      name: 'Portada',
      visibility: 'PRIVATE',
      widgets: [{ widget: 'NEWS', w: 12, h: 2, config: {} }],
    },
  });
  await page.route('https://img.example.com/**', (r) => r.abort());
  await page.route('**/widgets/*/data*', async (r) => {
    const real = await r.fetch();
    const list = news.map((n) => ({ ...n, imageUrl: 'https://img.example.com/' + n.id }));
    await r.fulfill({ response: real, json: { ...(await real.json()), news: list } });
  });
  await login(page, me);
  await page.goto('/d/' + id);
  const lead = page.locator('.press .lead');
  const list = page.locator('.press .headlines');
  await expect(lead).toContainText('Final Challenge');
  await expect(list.locator('a:not(.more)')).toHaveCount(4);
  await expect(page.locator('.press img')).toHaveCount(0);
  const [a, b] = [(await lead.boundingBox())!, (await list.boundingBox())!];
  expect(b.x).toBeGreaterThan(a.x + a.width);
});

test('noticias: la «x» de una etiqueta va centrada en su botón', async ({ page }) => {
  await page.route('**/api/v1/news?*', (r) =>
    r.fulfill({ json: { content: news, page: 0, size: 20, totalElements: 5, totalPages: 1 } }),
  );
  await login(page, {
    email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
    username: '',
  });
  await page.goto('/h/gaming/news');
  const x = page.getByRole('button', { name: /: Charizard/ });
  const [button, icon] = [(await x.boundingBox())!, (await x.locator('mat-icon').boundingBox())!];
  expect(Math.abs(icon.y + icon.height / 2 - (button.y + button.height / 2))).toBeLessThan(1.5);
  expect(Math.abs(icon.x + icon.width / 2 - (button.x + button.width / 2))).toBeLessThan(1.5);
  await page.locator('hc-news-card').first().screenshot({ path: 'test-results/news-tag.png' });
});
