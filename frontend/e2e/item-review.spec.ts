import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Reseñar y seguir un juego, de un toque (ADR-299). */
test('ficha: nota, seguimiento y fechas @mobile', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto(`/h/gaming/items/${process.env['E2E_ITEM_ID']}`);

  const tracking = page.getByRole('group', { name: 'Seguimiento' });
  const playing = tracking.getByRole('button', { name: 'Jugando' });
  await playing.click();
  await expect(playing).toHaveAttribute('aria-pressed', 'true');
  // Sin logros no hay progreso que enseñar (ADR-303)
  await expect(page.locator('hc-item-actions .progress')).toHaveCount(0);
  await page.getByLabel('Empezado', { exact: true }).fill('2026-10-12');
  await expect(page.locator('hc-date-pill').first()).toContainText('12 oct 2026');

  // Cinco estrellas con medias; el texto sale al elegir (ADR-302)
  const review = page.locator('hc-item-reviews');
  const stars = review.locator('.pick hc-rating .pick');
  const slider = review.getByRole('slider', { name: 'Tu nota en estrellas' });
  await expect(review.getByRole('textbox')).toHaveCount(0);
  await stars.scrollIntoViewIfNeeded();
  const box = (await stars.boundingBox())!;
  // Se desliza de la primera a la mitad de la quinta
  await page.mouse.move(box.x + 10, box.y + box.height / 2);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width * 0.86, box.y + box.height / 2, { steps: 4 });
  await page.mouse.up();
  await expect(slider).toHaveAttribute('aria-valuetext', '4,5 de 5 estrellas');
  await expect(review.getByText('Imprescindible')).toBeVisible();
  // Y con el teclado
  await slider.press('ArrowLeft');
  await expect(slider).toHaveAttribute('aria-valuetext', '4 de 5 estrellas');
  await review.getByRole('textbox', { name: 'Tu opinión (opcional)' }).fill('Muy bueno');
  await page.screenshot({ path: `test-results/review-${test.info().project.name}.png` });
  const axe = await new AxeBuilder({ page })
    .include('hc-item-reviews')
    .include('hc-item-actions')
    .analyze();
  expect(axe.violations.map((v) => v.id)).toEqual([]);
  await review.getByRole('button', { name: 'Publicar' }).click();
  await expect(review.locator('.mine')).toContainText('Muy bueno');
  await expect(
    review.locator('.mine').getByRole('img', { name: '4 de 5 estrellas' }),
  ).toBeVisible();
  // El reparto, una línea por estrella (ADR-304)
  const bars = review.locator('.bars li');
  await expect(bars).toHaveCount(5);
  for (const bar of await bars.all()) expect((await bar.boundingBox())!.height).toBeLessThan(40);
  await review.screenshot({ path: `test-results/reviews-${test.info().project.name}.png` });

  // Todo sigue ahí al volver a entrar
  await page.reload();
  await expect(playing).toHaveAttribute('aria-pressed', 'true');
  await expect(page.locator('hc-date-pill').first()).toContainText('12 oct 2026');
});

/** El progreso de un juego son sus logros de Steam (ADR-303); aquí, como los daría el servidor. */
test('ficha: los logros son el progreso de un juego @mobile', async ({ page, request }) => {
  await page.route(/\/api\/v1\/me\/items\/[0-9a-f-]+$/, async (route) => {
    const answer = await route.fetch();
    const item = await answer.json();
    item.progress = { achievements: 12, achievementsTotal: 48, percent: 25 };
    await route.fulfill({ response: answer, json: item });
  });
  await login(page, await registerVerified(request));
  await page.goto(`/h/gaming/items/${process.env['E2E_ITEM_ID']}`);
  const progress = page.locator('hc-item-actions .progress');
  await expect(progress).toContainText('Logros');
  await expect(progress).toContainText('12 / 48');
  await expect(progress.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '25');
  await progress.scrollIntoViewIfNeeded();
  await page.screenshot({ path: `test-results/achievements-${test.info().project.name}.png` });
  const axe = await new AxeBuilder({ page }).include('hc-item-actions').analyze();
  expect(axe.violations.map((v) => v.id)).toEqual([]);
});

/** Responder a una reseña: el campo ocupa todo el ancho y el texto no se corta (ADR-304). */
test('reseñas: responder a otra persona @mobile', async ({ page, request }) => {
  const project = test.info().project.name;
  const item = `/api/v1/items/${process.env['E2E_ITEM_ID']}`;
  const author = await memberHeaders(request, await registerVerified(request));
  const saved = await request.put(`${item}/reviews/me`, {
    headers: author,
    data: { rating: 9, title: 'Una joya', body: `Lo mejor del año (${project})` },
  });
  expect(saved.ok()).toBeTruthy();
  await login(page, await registerVerified(request));
  await page.goto(`/h/gaming/items/${process.env['E2E_ITEM_ID']}`);
  const review = page.locator('article.review', { hasText: `Lo mejor del año (${project})` });
  await review.getByRole('button', { name: 'Responder' }).click();
  const field = review.getByRole('textbox', { name: 'Escribe una respuesta' });
  await field.fill('Totalmente de acuerdo, y la banda sonora es una maravilla de principio a fin');
  expect((await field.boundingBox())!.width).toBeGreaterThan(200);
  await review.screenshot({ path: `test-results/reply-write-${project}.png` });
  await review.locator('form').getByRole('button', { name: 'Responder' }).click();
  await expect(review.locator('.said')).toContainText('banda sonora');
  await expect(review.getByRole('button', { name: 'Respuestas (1)' })).toBeVisible();
  // Al enviar, el campo vuelve a una línea
  await expect.poll(async () => (await field.boundingBox())!.height).toBeLessThan(40);
  // Tocar «5 estrellas» deja solo esas; otra vez, todas
  const reviews = page.locator('hc-item-reviews');
  const five = reviews.locator('.bars').getByRole('button', { name: /^5 estrellas/ });
  const filtered = page.waitForResponse((r) => r.url().includes('stars=5') && r.ok());
  await five.click();
  await filtered;
  await expect(five).toHaveAttribute('aria-pressed', 'true');
  await expect(reviews.getByText('Solo las de 5 estrellas')).toBeVisible();
  await expect(reviews.locator('article').getByRole('img', { name: /^[1-4] de 5/ })).toHaveCount(0);
  await expect(review).toBeVisible();
  await reviews.screenshot({ path: `test-results/reviews-only-${project}.png` });
  await reviews.getByRole('button', { name: 'Ver todas' }).click();
  await expect(five).toHaveAttribute('aria-pressed', 'false');
  await page.evaluate(() => (document.documentElement.style.colorScheme = 'dark'));
  await review.screenshot({ path: `test-results/reply-${project}.png` });
  const axe = await new AxeBuilder({ page }).include('hc-item-reviews').analyze();
  expect(axe.violations.map((v) => v.id)).toEqual([]);
});
