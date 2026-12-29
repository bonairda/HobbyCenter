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
  // Todas citan su fuente, con enlace a la original (ADR-367)
  const cited = page.getByRole('link', { name: 'Fuente: ' + news[0].source });
  await expect(cited.first()).toHaveAttribute('href', news[0].url);
  await expect(cards.locator('.source')).toHaveCount(5);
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

/** ADR-363: todas con el titular sobre su foto, la última más grande; una imagen rota no deja hueco. */
test('noticias en el dashboard: todas con el mismo estilo', async ({ page, request }) => {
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
  const tiles = page.locator('.press .tile');
  await expect(tiles).toHaveCount(5);
  await expect(tiles.first()).toContainText('Final Challenge');
  await expect(tiles.first()).toContainText('Fuente: ' + news[0].source);
  await expect(page.locator('.press img')).toHaveCount(0);
  const box = await Promise.all([0, 1, 4].map(async (i) => (await tiles.nth(i).boundingBox())!));
  expect(box[0].width).toBeGreaterThan(box[1].width * 1.5);
  // La última fila queda llena
  expect(box[2].x + box[2].width).toBeCloseTo(box[1].x + box[1].width, 0);
});

/** ADR-289: en el móvil la foto va entera y el titular debajo; todo lo demás, en un botón. */
test('noticias en el móvil: foto arriba, titular debajo y opciones en un menú', async ({
  page,
}) => {
  const list = news.map((n) => ({ ...n, imageUrl: 'https://img.example.com/' + n.id }));
  await page.route('https://img.example.com/**', (r) =>
    r.fulfill({
      contentType: 'image/svg+xml',
      body: '<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360"><rect width="640" height="360" fill="#48a"/></svg>',
    }),
  );
  await page.route('**/api/v1/news?*', (r) =>
    r.fulfill({ json: { content: list, page: 0, size: 20, totalElements: 5, totalPages: 1 } }),
  );
  await page.setViewportSize({ width: 390, height: 844 });
  await login(page, {
    email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
    username: '',
  });
  await page.goto('/h/gaming/news');
  const lead = page.locator('hc-news-card').first();
  const [img, title] = [
    (await lead.locator('img').boundingBox())!,
    (await lead.locator('.title').boundingBox())!,
  ];
  expect(title.y).toBeGreaterThanOrEqual(img.y + img.height);
  expect(img.width / img.height).toBeCloseTo(16 / 9, 1);
  const row = page.locator('hc-news-card').nth(1);
  expect((await row.locator('img').boundingBox())!.x).toBeGreaterThan(
    (await row.locator('.title').boundingBox())!.x,
  );
  await page.screenshot({ path: 'test-results/news-mobile.png' });
  await lead.getByRole('button', { name: 'Opciones de la noticia' }).click();
  await expect(page.getByRole('menuitem', { name: 'Compartir' })).toBeVisible();
  await expect(page.getByRole('menuitem', { name: 'Relacionar con un item' })).toBeVisible();
  await expect(page.getByRole('menuitem', { name: /Quitar relación: Charizard/ })).toHaveCount(1);
  await expect(page.getByRole('menuitem', { name: 'Ocultar noticia' })).toBeVisible();
});

/** ADR-351: cuatro principales en mosaico y el resto en titulares; a 320 px, nada se sale. */
test('noticias: las principales, delante y a lo grande', async ({ page, request }) => {
  const titles = [
    'Un RPG está a mitad de precio',
    'Poll: Which Box Art Is The Best?',
    'Black Clover anuncia su temporada final',
    'Epic Games regala una aventura de puzles',
    'Orbitals retrasa su lanzamiento',
    'Blue Box confirma la temporada 3',
    'Los creadores de Croc y su juego más raro',
    'Zelda estrena tráiler',
    'La historia de una mansión',
  ];
  const content = titles.map((title, i) => ({
    ...news[1],
    id: `0190a000-0000-7000-8000-0000000001${i}0`,
    title,
    source: i % 2 ? 'Vandal' : 'Nintendo Life',
    imageUrl: 'https://img.example.com/' + i,
  }));
  await page.route('https://img.example.com/**', (r) =>
    r.fulfill({
      contentType: 'image/svg+xml',
      body: '<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360"><rect width="640" height="360" fill="#48a"/></svg>',
    }),
  );
  await page.route('**/api/v1/news?*', (r) =>
    r.fulfill({ json: { content, page: 0, size: 20, totalElements: 9, totalPages: 1 } }),
  );
  await page.setViewportSize({ width: 1440, height: 900 });
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/news');
  const cards = page.locator('hc-news-card');
  await expect(cards).toHaveCount(9);
  const main = page.locator('hc-news-card.lead');
  await expect(main).toHaveCount(4);
  await expect(main.filter({ hasText: /precio|Poll|regala|Croc|mansión/ })).toHaveCount(0);
  // Dos filas llenas: ancha y estrecha, estrecha y ancha
  const box = await Promise.all([0, 1, 2, 3].map(async (i) => (await cards.nth(i).boundingBox())!));
  expect(box[1].y).toBe(box[0].y);
  expect(box[3].y).toBe(box[2].y);
  expect(box[0].width).toBeGreaterThan(box[1].width * 1.5);
  expect(box[3].width).toBeGreaterThan(box[2].width * 1.5);
  await expect(cards.nth(4)).toContainText('mitad de precio');
  // Las demás, con el mismo estilo (ADR-363)
  const rest = (await cards.nth(4).locator('img').boundingBox())!;
  expect(rest.width).toBeGreaterThan(300);
  const title = (await cards.nth(4).locator('.title').boundingBox())!;
  expect(title.y).toBeLessThan(rest.y + rest.height);
  await page.screenshot({ path: 'test-results/news-main.png' });

  await page.setViewportSize({ width: 320, height: 700 });
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth - innerWidth))
    .toBeLessThanOrEqual(0);
  await page.screenshot({ path: 'test-results/news-main-320.png' });
});
