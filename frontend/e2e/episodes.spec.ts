import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ANIME = `/h/anime-manga/items/${process.env['E2E_ANIME_ID']}`;

/** Por qué episodio vas y votarlos, en la ficha y en el tablero de seguimiento (ADR-121). */
test('episodios: apuntar por dónde vas, votar y terminar', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto(ANIME);
  const episode = page.getByRole('spinbutton', { name: 'Episodio' });
  await page.getByRole('button', { name: 'Episodio: +1' }).click();
  await expect(episode).toHaveValue('1');
  await expect(
    page.getByRole('group', { name: 'Seguimiento' }).getByRole('button', { name: 'Viendo' }),
  ).toHaveAttribute('aria-pressed', 'true');

  // Votar el episodio por el que voy
  await page.getByRole('button', { name: 'Votar Episodio 1' }).click();
  const stars = page.getByRole('menu').locator('hc-rating .pick');
  // Cuatro estrellas: el lado derecho de la cuarta
  // El tamaño de verdad, no el que se ve mientras el menú se abre creciendo
  const box = await stars.evaluate((e: HTMLElement) => ({
    width: e.offsetWidth,
    height: e.offsetHeight,
  }));
  await stars.click({ position: { x: box.width * 0.78, y: box.height / 2 } });
  await expect(page.getByRole('menu')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Episodio 1: tu nota es 4' })).toBeVisible();
  await expect(
    page.getByRole('button', { name: /^Episodio 1\. Nota media.*Tu nota: 4/ }),
  ).toBeVisible();

  // Marcar desde la lista que voy por el segundo
  await page.getByRole('button', { name: /^Episodio 2\./ }).click();
  await page.getByRole('menuitem', { name: 'Voy por aquí' }).click();
  await expect(episode).toHaveValue('2');
  await page.screenshot({ path: 'test-results/episodes.png', fullPage: true });
  const axe = await new AxeBuilder({ page })
    .include('hc-item-parts')
    .include('hc-item-actions')
    .analyze();
  expect(axe.violations.map((v) => v.id)).toEqual([]);

  // Los episodios se apuntan también desde el inicio, sin abrir la ficha
  await page.goto('/h/anime-manga');
  const going = page.locator('article.going');
  await expect(going).toContainText('Te queda 1');
  await expect(going.getByRole('button', { name: /^Episodio: uno más de/ })).toBeVisible();

  // Un episodio más desde el tablero: es el último y pasa a terminado
  await page.goto('/h/anime-manga/tracking');
  await page.getByRole('button', { name: /^Episodio siguiente de/ }).click();
  await expect(page.locator('section.column', { hasText: 'Completado' })).toContainText('3 / 3');
});

test('episodios: sin empezarlo se ve la lista, y cabe en un móvil', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.setViewportSize({ width: 320, height: 720 });
  await page.goto(ANIME);
  await expect(page.getByRole('heading', { name: 'Episodios' })).toBeVisible();
  // La ficha recorta lo que se sale, así que se mide cada parte del texto (en el móvil, `.info` no
  // tiene caja propia: sus partes van sueltas al lado de la portada, ADR-257)
  const parts = page.locator('.top .info > *');
  await expect(parts.first()).toBeVisible();
  const right = await parts.evaluateAll((all) =>
    Math.max(...all.map((part) => part.getBoundingClientRect().right)),
  );
  expect(right).toBeGreaterThan(0);
  expect(right).toBeLessThanOrEqual(320);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
});
