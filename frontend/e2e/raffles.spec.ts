import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

const ADMIN = {
  username: '',
  email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
};
const PIXEL =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';

/** Sorteos, anuncios secundarios, fechas y zonas de rendimiento (ADR-323, ADR-324). */
test('sorteo: se prepara en administración, sale al entrar una vez y se participa', async ({
  page,
  request,
}) => {
  const title = 'Sorteo E2E ' + Date.now().toString(36);
  const headers = await memberHeaders(request, ADMIN);
  // Solo para quien usa inglés y sigue LEGO: no estorba a las demás pruebas
  const me = await registerVerified(request);
  const own = await memberHeaders(request, me);
  const { settings } = await (await request.get('/api/v1/me', { headers: own })).json();
  const { theme, timezone, privacy } = settings;
  const saved = await request.patch('/api/v1/me/settings', {
    headers: own,
    data: { language: 'en', theme, timezone, privacy },
  });
  expect(saved.ok()).toBeTruthy();
  expect((await request.put('/api/v1/me/hobbies/lego', { headers: own })).ok()).toBeTruthy();

  await login(page, ADMIN);
  await page.goto('/admin/raffles');
  await page.getByRole('button', { name: 'Nuevo sorteo' }).click();
  await page
    .getByRole('textbox', { name: /Título/ })
    .first()
    .fill(title);
  await page
    .getByRole('textbox', { name: /^Texto/ })
    .first()
    .fill('Una caja de sobres');
  await page.locator('input[type=file]').setInputFiles({
    name: 'caja.png',
    mimeType: 'image/png',
    buffer: Buffer.from(PIXEL, 'base64'),
  });
  await expect(page.locator('aside img')).toBeVisible();
  for (const [segment, value] of [
    ['Idioma', 'English'],
    ['Siguen un hobby', 'LEGO'],
  ]) {
    await page.getByRole('button', { name: 'Añadir segmento' }).click();
    await page.getByRole('combobox', { name: 'Segmento' }).last().click();
    await page.getByRole('option', { name: segment }).click();
    await page
      .getByRole('combobox', { name: segment === 'Idioma' ? 'Idioma' : 'Hobby' })
      .last()
      .click();
    await page.getByRole('option', { name: value }).click();
  }
  await expect(page.getByRole('status').filter({ hasText: 'Personas: ' })).toBeVisible();
  await page.getByRole('checkbox', { name: 'Publicado' }).check();
  await page.evaluate(() => scrollTo(0, 0));
  await page.waitForTimeout(300);
  await page.screenshot({ path: 'test-results/raffle-admin.png' });
  await page.getByRole('button', { name: 'Guardar' }).click();
  const row = page.getByRole('listitem').filter({ hasText: title });
  await expect(row).toContainText('Abierto');
  const all = await (await request.get('/api/v1/admin/raffles', { headers })).json();
  const raffle = all.find((r: { title: { es: string } }) => r.title.es === title);

  try {
    await page.context().clearCookies();
    await page.evaluate(() => localStorage.clear());
    await login(page, me);
    const popup = page.getByRole('dialog').filter({ hasText: title });
    await expect(popup).toBeVisible();
    await page.waitForTimeout(500);
    await page.screenshot({ path: 'test-results/raffle-popup.png' });
    await popup.getByRole('link', { name: 'See more' }).click();
    await expect(page).toHaveURL(/\/raffles$/);
    await page.getByRole('button', { name: 'Join' }).click();
    await expect(page.getByText('You are in')).toBeVisible();
    await page.screenshot({ path: 'test-results/raffle-page.png' });
    await expect(page.getByRole('link', { name: 'Raffles' }).first()).toBeAttached();
    // La ventana no vuelve a salir
    const asked = page.waitForResponse('**/api/v1/raffles/popup');
    await page.goto('/');
    expect(await (await asked).json()).toEqual([]);
    await expect(page.getByRole('dialog')).toHaveCount(0);
  } finally {
    await request.delete('/api/v1/admin/raffles/' + raffle.id, { headers });
  }
});

test('una tienda verificada y una persona con permiso organizan los suyos', async ({
  page,
  request,
}) => {
  const tag = Date.now().toString(36);
  const headers = await memberHeaders(request, ADMIN);
  const owner = await registerVerified(request);
  const own = await memberHeaders(request, owner);
  const shop = await (
    await request.post('/api/v1/shops', { headers: own, data: { name: 'Sorteos ' + tag } })
  ).json();

  await login(page, owner);
  const panel = `/shop/${shop.slug}/raffles`;
  await page.goto(panel);
  await expect(page.getByText('cuando verifiquemos tu tienda')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Nuevo sorteo' })).toHaveCount(0);
  await page.screenshot({ path: 'test-results/hosted-blocked.png' });
  const verified = await request.put(`/api/v1/admin/shops/${shop.id}/verification`, {
    headers,
    data: { verified: true },
  });
  expect(verified.ok()).toBeTruthy();

  await page.reload();
  await page.getByRole('button', { name: 'Nuevo sorteo' }).click();
  await page
    .getByRole('textbox', { name: /Título/ })
    .first()
    .fill('Caja ' + tag);
  await page.getByRole('checkbox', { name: 'Publicado' }).check();
  // Ni a quién va ni la ventana: eso es de la administración
  await expect(page.getByRole('checkbox')).toHaveCount(1);
  await expect(page.getByRole('button', { name: 'Añadir segmento' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Guardar' })).toBeDisabled();
  await page.getByRole('textbox', { name: /Bases/ }).first().fill('Una participación por persona');
  await page.screenshot({ path: 'test-results/hosted-form.png', fullPage: true });
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: 'Caja ' + tag })).toContainText(
    'Abierto',
  );
  await page.screenshot({ path: 'test-results/hosted-list.png' });

  try {
    // Quien lo organiza lo ve sin botón de participar
    await page.goto('/raffles');
    const card = page.getByRole('article').filter({ hasText: 'Caja ' + tag });
    await expect(card.getByRole('link', { name: 'Organiza Sorteos ' + tag })).toHaveAttribute(
      'href',
      '/s/' + shop.slug,
    );
    await expect(card.getByRole('button', { name: 'Participar' })).toHaveCount(0);
    await expect(page.getByRole('link', { name: 'Mis sorteos' })).toHaveCount(0);

    // La administración da el permiso desde la ficha de la persona
    const { id } = await (await request.get('/api/v1/me', { headers: own })).json();
    await page.context().clearCookies();
    await page.evaluate(() => localStorage.clear());
    await login(page, ADMIN);
    await page.goto('/admin/users?q=' + owner.username);
    await page.getByRole('row', { name: new RegExp(owner.username) }).click();
    await page.getByRole('button', { name: 'Cuenta y funciones' }).click();
    await page.getByRole('tab', { name: 'Funciones' }).click();
    const given = page.waitForResponse(
      (r) => r.url().includes(`/users/${id}/entitlements`) && r.request().method() === 'POST',
    );
    await page.getByRole('switch', { name: 'Puede organizar sorteos' }).click();
    expect((await given).ok()).toBeTruthy();
    await page.screenshot({ path: 'test-results/hosted-grant.png' });
    await page.goto('/admin/raffles');
    await expect(page.getByRole('listitem').filter({ hasText: 'Caja ' + tag })).toContainText(
      'Organiza Sorteos ' + tag,
    );

    await page.context().clearCookies();
    await page.evaluate(() => localStorage.clear());
    await login(page, owner);
    await page.goto('/raffles');
    await page.getByRole('link', { name: 'Mis sorteos' }).click();
    await expect(page.getByRole('button', { name: 'Nuevo sorteo' })).toBeVisible();
    await page.setViewportSize({ width: 320, height: 700 });
    await page.goto(panel);
    await page.getByRole('button', { name: 'Nuevo sorteo' }).click();
    const extra = () =>
      page.evaluate(
        () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
      );
    expect(await extra()).toBeLessThanOrEqual(0);
    await page.goto('/raffles');
    await expect(card).toBeVisible();
    expect(await extra()).toBeLessThanOrEqual(0);
    await page.screenshot({ path: 'test-results/hosted-mobile.png' });
  } finally {
    const all = await (await request.get('/api/v1/admin/raffles', { headers })).json();
    const made = all.find((r: { title: { es: string } }) => r.title.es === 'Caja ' + tag);
    if (made) await request.delete('/api/v1/admin/raffles/' + made.id, { headers });
  }
});

test('un sorteo para personas elegidas solo les sale a ellas', async ({ page, request }) => {
  const title = 'Elegidas ' + Date.now().toString(36);
  const headers = await memberHeaders(request, ADMIN);
  const chosen = await registerVerified(request);
  const other = await registerVerified(request);
  await login(page, ADMIN);
  await page.goto('/admin/raffles');
  await page.getByRole('button', { name: 'Nuevo sorteo' }).click();
  await page
    .getByRole('textbox', { name: /Título/ })
    .first()
    .fill(title);
  await page.getByRole('checkbox', { name: 'Ventana al entrar' }).uncheck();
  await page.getByRole('checkbox', { name: 'Publicado' }).check();
  await page.getByRole('radio', { name: 'Personas elegidas' }).check();
  await expect(page.getByRole('button', { name: 'Añadir segmento' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Guardar' })).toBeDisabled();
  await page.getByRole('textbox', { name: 'Buscar personas' }).fill(chosen.username);
  await page.getByRole('button', { name: new RegExp(chosen.username) }).click();
  await expect(page.getByText('@' + chosen.username)).toBeVisible();
  await page.screenshot({ path: 'test-results/raffle-people.png' });
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: title })).toContainText(
    'Personas elegidas',
  );
  const all = await (await request.get('/api/v1/admin/raffles', { headers })).json();
  const raffle = all.find((r: { title: { es: string } }) => r.title.es === title);
  try {
    const outsider = await memberHeaders(request, other);
    const hidden = await (await request.get('/api/v1/raffles', { headers: outsider })).json();
    expect(hidden.some((r: { id: string }) => r.id === raffle.id)).toBe(false);
    await page.context().clearCookies();
    await page.evaluate(() => localStorage.clear());
    await page.setViewportSize({ width: 390, height: 800 });
    await login(page, chosen);
    await page.goto('/notifications');
    await page.getByText('El equipo te ha elegido: ' + title).click();
    await expect(page).toHaveURL(/\/raffles$/);
    const card = page.getByRole('article').filter({ hasText: title });
    await expect(card).toContainText('Por invitación');
    await card.getByRole('button', { name: 'Participar', exact: true }).click();
    await expect(card.getByText('Participas')).toBeVisible();
    await page.screenshot({ path: 'test-results/raffle-invited.png' });
  } finally {
    await request.delete('/api/v1/admin/raffles/' + raffle.id, { headers });
  }
});

test('un anuncio secundario y fijo sale en Inicio y no se puede cerrar', async ({
  page,
  request,
}) => {
  const text = 'Fijo E2E ' + Date.now().toString(36);
  await login(page, ADMIN);
  await page.goto('/admin/announcements');
  await page.getByRole('button', { name: 'Nuevo anuncio' }).click();
  await page
    .getByRole('textbox', { name: /Texto del anuncio/ })
    .first()
    .fill(text);
  await page.getByRole('radio', { name: /Secundario/ }).check();
  await page.getByRole('checkbox', { name: 'No se puede cerrar' }).check();
  await page.screenshot({ path: 'test-results/announcement-editor.png', fullPage: true });
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: text })).toContainText('fijo');
  await page.screenshot({ path: 'test-results/announcement-list.png' });
  const headers = await memberHeaders(request, ADMIN);
  const all = await (await request.get('/api/v1/admin/announcements', { headers })).json();
  const made = all.find((a: { message: { es: string } }) => a.message.es === text);
  try {
    await page.goto('/');
    const card = page.getByRole('list', { name: 'Anuncios' }).getByText(text);
    await expect(card).toBeVisible();
    await expect(
      page.getByRole('listitem').filter({ hasText: text }).getByRole('button'),
    ).toHaveCount(0);
    await page.screenshot({ path: 'test-results/announcement-home.png' });
    await page.goto('/explore');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expect(page.getByText(text)).toHaveCount(0);
  } finally {
    await request.delete('/api/v1/admin/announcements/' + made.id, { headers });
  }
});

test('rendimiento por zonas y sesiones de una alerta', async ({ page }) => {
  await login(page, ADMIN);
  await page.goto('/admin/performance');
  const paths = page.locator('table tbody tr');
  await expect(paths.first()).toBeVisible();
  await expect(page.getByRole('cell', { name: /^[A-Z]+ \/admin/ })).toHaveCount(0);
  await page.getByRole('option', { name: 'Administración' }).click();
  await expect(page.getByRole('cell', { name: /^[A-Z]+ \/admin/ }).first()).toBeVisible();
  await page.screenshot({ path: 'test-results/performance.png' });
});
