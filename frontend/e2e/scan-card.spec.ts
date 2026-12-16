import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * Leer una carta con la cámara (ADR-127): el nombre, arriba, y la colección, el número y el año,
 * abajo. La cámara es un lienzo con una carta dibujada, en vertical como la de un móvil.
 */
async function fakeCamera(page: Page, name: string, footer: string[], dark = false): Promise<void> {
  await page.addInitScript(
    ([name, footer, dark]) => {
      const draw = () => {
        const canvas = document.createElement('canvas');
        canvas.width = 1440;
        canvas.height = 2560;
        const c = canvas.getContext('2d')!;
        const paint = () => {
          c.fillStyle = '#6b5a48';
          c.fillRect(0, 0, 1440, 2560);
          // La carta ocupa el recuadro que se ve en pantalla
          const [x, y, w, h] = [70, 365, 1300, 1816];
          c.fillStyle = dark ? '#15130f' : '#e9dfc4';
          c.fillRect(x, y, w, h);
          c.fillStyle = '#7fa6c9';
          c.fillRect(x + 90, y + 260, w - 180, 720);
          c.fillStyle = dark ? '#f4f4f4' : '#1a1712';
          c.font = 'bold 74px Georgia, serif';
          c.fillText(name, x + 90, y + 160);
          c.font = '34px Georgia, serif';
          c.fillText('Cuando esta carta entra, roba una carta.', x + 110, y + 1180);
          c.font = 'bold 32px Arial, sans-serif';
          footer.forEach((line, i) => c.fillText(line, x + 80, y + h - 105 + i * 46));
        };
        paint();
        setInterval(paint, 100);
        return canvas.captureStream(10);
      };
      navigator.mediaDevices.getUserMedia = () => Promise.resolve(draw());
    },
    [name, footer, dark] as const,
  );
}

test('escanear una carta: nombre, colección, número y año @mobile', async ({ page, request }) => {
  await fakeCamera(
    page,
    'Carta MAGIC E2E',
    ['R 0284', 'EEE • EN   © 2026 Wizards of the Coast'],
    true,
  );
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('button', { name: 'Activar cámara' }).click();
  await expect(page.locator('.zone.footer')).toBeVisible();
  await page.waitForTimeout(500);
  await page.screenshot({ path: `test-results/scan-card-${test.info().project.name}.png` });
  await page.getByRole('button', { name: 'Leer la carta' }).click();

  await expect(page.getByText('Leído en la carta: EEE · n.º 284 · 2026')).toBeVisible({
    timeout: 45_000,
  });
  const first = page.locator('.results li').first();
  await expect(first).toContainText('Carta MAGIC E2E');
  await expect(first).toContainText('Es esta edición');
  await page.screenshot({
    path: `test-results/scan-card-result-${test.info().project.name}.png`,
    fullPage: true,
  });

  // Corregir a mano: otra edición, que no está
  await page.getByLabel('Pie: colección, número y año').fill('R 0099\nQQQ • EN');
  await page.getByRole('button', { name: 'Buscar', exact: true }).click();
  await expect(page.getByText('Tu edición no está en el catálogo')).toBeVisible();
  await expect(page.locator('.results li').first()).toContainText('Carta MAGIC E2E');
  await expect(page.getByText('Es esta edición')).toHaveCount(0);
});
