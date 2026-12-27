import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * El icono, en el centro de su botón (ADR-345). Safari da otra altura a la línea de texto del botón:
 * se imita cambiándola, y el icono no se tiene que mover.
 */
test('los iconos quedan en el centro de su botón', async ({ page, request }) => {
  await page.setViewportSize({ width: 393, height: 852 });
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/catalog');
  await expect(page.locator('hc-quick-track button').first()).toBeVisible();
  await expect(page.locator('hc-quick-add button').first()).toBeVisible();
  for (const line of ['normal', '10px', '30px']) {
    const off = await page.evaluate((lineHeight) => {
      const out: string[] = [];
      for (const b of document.querySelectorAll<HTMLElement>('.mat-mdc-icon-button')) {
        b.style.lineHeight = lineHeight;
        const icon = b.querySelector(':scope > .mat-icon');
        const box = b.getBoundingClientRect();
        if (!icon || !box.width) continue;
        const r = icon.getBoundingClientRect();
        const x = r.x + r.width / 2 - box.x - box.width / 2;
        const y = r.y + r.height / 2 - box.y - box.height / 2;
        if (Math.abs(x) > 0.5 || Math.abs(y) > 0.5) out.push(`${icon.textContent}: ${x}, ${y}`);
      }
      return out;
    }, line);
    expect(off, `línea de ${line}`).toEqual([]);
  }
});
