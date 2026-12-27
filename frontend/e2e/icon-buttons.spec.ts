import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Cuánto se separa cada icono del centro de su botón, si es más de medio píxel. */
function offCentre(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const out: string[] = [];
    for (const b of document.querySelectorAll<HTMLElement>('.mat-mdc-icon-button')) {
      const icon = b.querySelector(':scope > .mat-icon');
      const box = b.getBoundingClientRect();
      if (!icon || !box.width) continue;
      const r = icon.getBoundingClientRect();
      const x = r.x + r.width / 2 - box.x - box.width / 2;
      const y = r.y + r.height / 2 - box.y - box.height / 2;
      if (Math.abs(x) > 0.6 || Math.abs(y) > 0.6) out.push(`${icon.textContent}: ${x}, ${y}`);
    }
    return out;
  });
}

/** El icono, en el centro de su botón (ADR-345), también con la letra de Android agrandada. */
test('los iconos quedan en el centro de su botón', async ({ page, request }) => {
  await page.setViewportSize({ width: 448, height: 997 });
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/catalog');
  await expect(page.locator('hc-quick-track button').first()).toBeVisible();
  await expect(page.locator('hc-quick-add button').first()).toBeVisible();
  expect(await offCentre(page)).toEqual([]);
  // Como en la app Android: crece la letra, no la caja, y se marca la página
  for (const zoom of [1.15, 1.3]) {
    await page.evaluate((k) => {
      document.documentElement.classList.add('text-zoomed');
      const grow = (e: HTMLElement) => {
        e.style.fontSize = '';
        e.style.fontSize = parseFloat(getComputedStyle(e).fontSize) * k + 'px';
      };
      document.querySelectorAll<HTMLElement>('.mat-mdc-icon-button').forEach((b) => {
        grow(b);
        b.querySelectorAll<HTMLElement>('.mat-icon').forEach(grow);
      });
    }, zoom);
    expect(await offCentre(page), `letra × ${zoom}`).toEqual([]);
  }
});
