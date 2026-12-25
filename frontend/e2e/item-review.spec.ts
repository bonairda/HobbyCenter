import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Reseñar y seguir un juego, de un toque (ADR-299). */
test('ficha: nota, seguimiento, progreso y fechas @mobile', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto(`/h/gaming/items/${process.env['E2E_ITEM_ID']}`);

  const tracking = page.getByRole('group', { name: 'Seguimiento' });
  const playing = tracking.getByRole('button', { name: 'Jugando' });
  await playing.click();
  await expect(playing).toHaveAttribute('aria-pressed', 'true');
  const progress = page.getByRole('slider', { name: /Progreso/ });
  await progress.fill('40');
  await expect(page.locator('.progress output')).toHaveText('40 %');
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

  // Todo sigue ahí al volver a entrar
  await page.reload();
  await expect(playing).toHaveAttribute('aria-pressed', 'true');
  await expect(page.locator('.progress output')).toHaveText('40 %');
  await expect(page.locator('hc-date-pill').first()).toContainText('12 oct 2026');
});
