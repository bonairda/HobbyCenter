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

  // Las diez notas, en una fila; el texto sale al elegir una
  const review = page.locator('hc-item-reviews');
  const scale = review.locator('.scale label');
  const tops = await scale.evaluateAll((all) => all.map((l) => l.getBoundingClientRect().top));
  expect(new Set(tops).size).toBe(1);
  await expect(review.getByRole('textbox')).toHaveCount(0);
  await scale.nth(7).click();
  await expect(review.getByRole('radio', { name: '8' })).toBeChecked();
  await review.getByRole('textbox', { name: 'Tu opinión (opcional)' }).fill('Muy bueno');
  await page.screenshot({ path: `test-results/review-${test.info().project.name}.png` });
  const axe = await new AxeBuilder({ page })
    .include('hc-item-reviews')
    .include('hc-item-actions')
    .analyze();
  expect(axe.violations.map((v) => v.id)).toEqual([]);
  await review.getByRole('button', { name: 'Publicar' }).click();
  await expect(review.locator('.mine')).toContainText('Muy bueno');

  // Todo sigue ahí al volver a entrar
  await page.reload();
  await expect(playing).toHaveAttribute('aria-pressed', 'true');
  await expect(page.locator('.progress output')).toHaveText('40 %');
  await expect(page.locator('hc-date-pill').first()).toContainText('12 oct 2026');
});
