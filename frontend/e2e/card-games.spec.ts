import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** ADR-124: antes de entrar en las cartas se elige el juego, y dentro solo sale lo suyo. */
test('cartas: se elige el juego antes de entrar y no se mezclan', async ({ page }) => {
  await page.goto('/h/tcg/catalog');
  await expect(page).toHaveURL(/\/h\/tcg\/choose/);
  await expect(page.locator('hc-hobby-tabs')).toHaveCount(0);
  await page.screenshot({ path: 'test-results/card-games.png', fullPage: true });

  // Elegir lleva a donde se iba
  await page.locator('hc-section-picker a', { hasText: 'Pokémon' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/catalog/);
  await expect(page.locator('h1')).toContainText('Pokémon');
  await page.getByLabel('Buscar en el catálogo').fill('E2E');
  await expect(page.getByText('Carta POKEMON E2E').first()).toBeVisible();
  await expect(page.getByText('Carta MAGIC E2E')).toHaveCount(0);
  await page.screenshot({ path: 'test-results/card-game-catalog.png' });

  // Se mantiene al recargar y al cambiar de apartado
  await page.reload();
  await expect(page.locator('h1')).toContainText('Pokémon');
  await page.getByRole('tab', { name: 'Lanzamientos' }).click();
  await expect(page.locator('hc-hobby-tabs .section')).toContainText('Pokémon');

  // Cambiar de juego vuelve al mismo apartado
  await page.locator('hc-hobby-tabs .section a').click();
  await page.locator('hc-section-picker a', { hasText: 'Magic' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/releases/);
  await expect(page.locator('hc-hobby-tabs .section')).toContainText('Magic');
});

test('cartas: el menú lateral lleva a cada juego', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/explore');
  const menu = page.locator('mat-sidenav');
  await menu.getByRole('link', { name: 'Pokémon' }).click();
  await expect(page.locator('h1')).toHaveText('Pokémon');
  await page.goto('/h/tcg/collection');
  await expect(page.locator('h1')).toContainText('Pokémon');
  // Un hobby que no se divide no pregunta nada
  await page.goto('/h/gaming/catalog');
  await expect(page).toHaveURL(/\/h\/gaming\/catalog/);
});
