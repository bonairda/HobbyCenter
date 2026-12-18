import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * Leer una carta con la cámara (ADR-127): el nombre, arriba, y la colección, el número y el año,
 * abajo. La cámara es un lienzo con una carta dibujada, en vertical como la de un móvil.
 */
async function fakeCamera(
  page: Page,
  name: string,
  footer: string[],
  dark = false,
  place = { x: 70, y: 365, scale: 1, tilt: 0 },
): Promise<void> {
  await page.addInitScript(
    ([name, footer, dark, place]) => {
      const draw = () => {
        const canvas = document.createElement('canvas');
        canvas.width = 1440;
        canvas.height = 2560;
        const c = canvas.getContext('2d')!;
        const paint = () => {
          c.fillStyle = '#6b5a48';
          c.fillRect(0, 0, 1440, 2560);
          // La carta ocupa el recuadro que se ve en pantalla
          c.save();
          c.translate(place.x, place.y);
          c.rotate((place.tilt * Math.PI) / 180);
          c.scale(place.scale, place.scale);
          const [x, y, w, h] = [0, 0, 1300, 1816];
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
          c.restore();
        };
        paint();
        setInterval(paint, 100);
        return canvas.captureStream(10);
      };
      navigator.mediaDevices.getUserMedia = () => Promise.resolve(draw());
    },
    [name, footer, dark, place] as const,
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
  // En un móvil se abre sola (ADR-151)
  if (test.info().project.name !== 'mobile') {
    await page.getByRole('button', { name: 'Activar cámara' }).click();
  }
  // Se lee sola, sin pulsar nada (ADR-152)
  // y sale en una ventana (ADR-157)
  const popup = page.getByRole('dialog');
  await expect(popup).toContainText('Carta encontrada', { timeout: 45_000 });
  await expect(popup).toContainText('Carta MAGIC E2E');
  await expect(popup).toContainText('Es esta edición');
  await page.screenshot({ path: `test-results/scan-popup-${test.info().project.name}.png` });
  await popup.getByRole('button', { name: 'Cerrar' }).click();
  // Al cerrar, la cámara se apaga; mientras estaba la ventana, solo en pausa (ADR-158)
  await expect(page.locator('.camera.on')).toHaveCount(0);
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

test('escanear una carta pequeña, torcida y fuera del recuadro', async ({ page, request }) => {
  await fakeCamera(
    page,
    'Carta MAGIC E2E',
    ['R 0284', 'EEE • EN   © 2026 Wizards of the Coast'],
    true,
    { x: 430, y: 820, scale: 0.68, tilt: 1.5 },
  );
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('button', { name: 'Activar cámara' }).click();
  await expect(page.locator('.found-card')).toBeVisible();
  await page.screenshot({ path: 'test-results/scan-found.png' });
  await expect(page.getByRole('dialog')).toContainText('Es esta edición', { timeout: 45_000 });
  await page.getByRole('button', { name: 'Cerrar' }).click();
  await expect(page.locator('.results li').first()).toContainText('Es esta edición');
  await expect(page.getByRole('button', { name: 'Escanear otra' })).toBeVisible();

  // Entrar en la ficha y volver no pierde el resultado (ADR-154)
  await page.locator('.results li a').first().click();
  await expect(page).toHaveURL(/\/h\/tcg\/items\//);
  await page.locator('main a.back', { hasText: 'Volver' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/scan/);
  await expect(page.locator('.results li').first()).toContainText('Es esta edición');
  await expect(page.locator('.camera.on')).toHaveCount(0);
});

/** ADR-157: si no se reconoce, se dice, y se puede reintentar o buscar a mano. */
test('una carta que no se reconoce: volver a intentar o buscar a mano', async ({
  page,
  request,
}) => {
  test.setTimeout(120_000);
  await fakeCamera(page, '~ ~ ~', ['- - -']);
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('button', { name: 'Activar cámara' }).click();
  const popup = page.getByRole('dialog');
  await expect(popup).toContainText('No se ha podido leer la carta', { timeout: 60_000 });
  await page.screenshot({ path: 'test-results/scan-failed.png' });

  // Volver a intentar abre otra vez la cámara
  await popup.getByRole('button', { name: 'Volver a intentar' }).click();
  await expect(popup).toHaveCount(0);
  await expect(page.locator('.camera.on')).toBeVisible();
  await expect(popup).toContainText('No se ha podido leer la carta', { timeout: 60_000 });

  // A mano, por nombre y número, y se añade
  await popup.getByLabel('Nombre de la carta').fill('zzzzqqqq');
  await popup.getByRole('button', { name: 'Buscar', exact: true }).click();
  await expect(popup).toContainText('No hay ninguna carta así');
  await popup.getByLabel('Nombre de la carta').fill('Carta MAGIC E2E');
  await popup.getByLabel('Número').fill('284');
  await popup.getByRole('button', { name: 'Buscar', exact: true }).click();
  await expect(popup.locator('.chosen')).toContainText('Carta MAGIC E2E');
  await popup.getByRole('button', { name: 'Añadir' }).click();
  await expect(page.getByText('añadido a tu colección')).toBeVisible();
  // Añadida, sigue con la siguiente
  await expect(page.locator('.camera.on')).toBeVisible();
});
