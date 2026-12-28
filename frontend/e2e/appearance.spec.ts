import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Fase 25 (ADR-098): la apariencia se aplica al momento, se guarda en la cuenta y vuelve a lo de siempre. */
test('apariencia: temas, botones solo con icono, letra y «Lo de siempre»', async ({
  page,
  request,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/gaming/catalog');
  await expect(page.locator('hc-item-card').first()).toBeVisible();
  await page.screenshot({ path: 'test-results/appearance-catalog-vivid.png' });
  await page.goto('/settings/appearance');
  const html = page.locator('html');
  await expect(html).toHaveClass(/theme-vivid/);
  await expect(page.getByRole('heading', { name: 'Tu estilo' })).toBeVisible();
  await page.screenshot({ path: 'test-results/appearance-vivid.png', fullPage: true });

  for (const [name, cls] of [
    ['Pastel', 'theme-pastel'],
    ['Retro', 'theme-retro'],
    ['Oscuro intenso', 'theme-deep'],
  ] as const) {
    await page.getByRole('radio', { name: new RegExp(`^${name}`) }).click();
    await expect(html).toHaveClass(new RegExp(cls));
    await page.screenshot({ path: `test-results/appearance-${cls}.png`, fullPage: true });
  }

  // Botones solo con icono: el texto no se ve, pero sigue siendo el nombre accesible
  await page.getByText('Botones y letra', { exact: true }).click();
  await page.getByRole('radio', { name: 'Solo icono' }).click();
  await expect(html).toHaveClass(/buttons-icon/);
  const add = page.locator('.preview').getByRole('button', { name: 'Añadir', includeHidden: true });
  const label = add.locator('.mdc-button__label');
  expect(await label.evaluate((el) => el.getBoundingClientRect().width)).toBeLessThanOrEqual(1);

  await page.getByRole('radio', { name: 'Muy grande' }).click();
  await expect(html).toHaveClass(/font-size-xlarge/);
  await page.getByText('Listas y tarjetas', { exact: true }).click();
  await page.getByLabel('Precio').uncheck();
  await expect(html).toHaveClass(/cards-no-price/);

  // La copia con la que se entra con mala red lleva lo último, no lo de al entrar
  await expect
    .poll(() =>
      page.evaluate(async () => {
        for (const name of await caches.keys()) {
          const found = await (await caches.open(name)).match('/__saved/me');
          if (found) return ((await found.json()) as { settings: unknown }).settings;
        }
        return null;
      }),
    )
    .toMatchObject({ appearance: { theme: 'DEEP', buttons: 'ICON', fontSize: 'XLARGE' } });

  // Guardado en la cuenta: al recargar sigue igual
  await page.reload();
  await expect(html).toHaveClass(/theme-deep/);
  await expect(html).toHaveClass(/buttons-icon/);
  await expect(page.getByRole('heading', { name: 'Tu estilo' })).toBeVisible();
  await page.screenshot({ path: 'test-results/appearance-custom.png', fullPage: true });

  // Lo de siempre
  await page.getByRole('button', { name: /Lo de siempre/, includeHidden: true }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: /Confirmar|Aceptar/ })
    .click();
  await expect(html).toHaveClass(/theme-vivid/);
  await expect(html).toHaveClass(/buttons-icon-text/);
  await expect(html).not.toHaveClass(/cards-no-price/);
});

/** ADR-269: el tema manda sobre el color principal; antes solo se veía con el azul. */
test('apariencia: Retro y Pastel cambian los fondos con cualquier color', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/settings/appearance');
  // Ponerlo y leerlo a la vez: al acabar de cargar, la web vuelve a poner el tema de la cuenta
  const surface = (accent: string, theme: string) =>
    page.evaluate(
      ([a, t]) => {
        const root = document.documentElement;
        const before = root.className;
        root.className = before
          .replace(/accent-\w+/, 'accent-' + a)
          .replace(/theme-\w+/, 'theme-' + t);
        const probe = document.createElement('i');
        probe.style.background = 'var(--mat-sys-surface-container)';
        document.body.append(probe);
        const seen = {
          classes: root.className,
          color: getComputedStyle(probe).backgroundColor,
        };
        probe.remove();
        root.className = before;
        return seen;
      },
      [accent, theme],
    );
  await expect(page.locator('html')).toHaveClass(/accent-\w+/);
  for (const accent of ['azure', 'violet', 'orange']) {
    const colors = new Set<string>();
    for (const theme of ['calm', 'pastel', 'retro']) {
      const seen = await surface(accent, theme);
      expect(seen.classes).toContain('accent-' + accent);
      expect(seen.classes).toContain('theme-' + theme);
      colors.add(seen.color);
    }
    expect(colors.size, accent).toBe(3);
  }
});
