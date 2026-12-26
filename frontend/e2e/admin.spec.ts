import { expect, test } from '@playwright/test';
import { login, newAccount, PASSWORD, registerVerified } from './support';

/** Panel de administración (Fase 23). */
const ADMIN_EMAIL = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

test.beforeEach(async ({ page }) => {
  await login(page, { email: ADMIN_EMAIL, username: '' });
});

test('panel: menú por áreas, migas de pan y buscador con Ctrl+K', async ({ page }) => {
  await page.goto('/admin');
  const menu = page.getByRole('navigation', { name: 'Administración' });
  for (const area of ['Catálogo', 'Comunidad', 'Personas', 'Configuración', 'Sistema']) {
    await expect(menu.getByRole('heading', { name: area })).toBeVisible();
  }
  await menu.getByRole('link', { name: 'Usuarios' }).click();
  await expect(page).toHaveURL(/\/admin\/users/);
  const crumbs = page.getByRole('navigation', { name: 'Estás en' });
  await expect(crumbs).toContainText('Personas');
  await expect(crumbs.getByRole('link', { name: 'Usuarios' })).toHaveAttribute(
    'aria-current',
    'page',
  );
  await page.screenshot({ path: 'test-results/admin-nav.png' });

  // Ctrl+K: buscar una pantalla y abrirla con el teclado
  await page.keyboard.press('Control+k');
  const box = page.getByRole('combobox', { name: 'Buscar pantallas, personas, items o tiendas' });
  await expect(box).toBeFocused();
  await box.fill('audit');
  await expect(page.getByRole('option', { name: /Auditoría/ })).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-command.png' });
  await box.press('Enter');
  await expect(page).toHaveURL(/\/admin\/audit/);

  // Una persona por su usuario lleva a su ficha
  await page.keyboard.press('Control+k');
  await box.fill('e2eadmin');
  await page
    .getByRole('option', { name: /@e2eadmin/ })
    .first()
    .click();
  await expect(page).toHaveURL(/\/admin\/users\/[0-9a-f-]{36}$/);
  await expect(page.getByRole('heading', { name: /@e2eadmin/ })).toBeVisible();
});

test('panel en el móvil: el menú se abre con «Secciones»', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/admin');
  const menu = page.getByRole('navigation', { name: 'Administración' });
  await expect(menu).toBeHidden();
  await page.getByRole('button', { name: 'Secciones' }).click();
  await expect(menu).toBeVisible();
  await menu.getByRole('link', { name: 'Reportes' }).click();
  await expect(page).toHaveURL(/\/admin\/reports/);
  await expect(menu).toBeHidden();
  await page.screenshot({ path: 'test-results/admin-mobile.png' });
});

test('resumen: bandeja «Por hacer», estado del sistema y tendencias', async ({ page, request }) => {
  // Un enlace sospechoso de una cuenta nueva deja algo en la revisión preventiva
  const newbie = await registerVerified(request);
  const token = (
    await (
      await request.post('/api/v1/auth/login', {
        data: { identifier: newbie.email, password: PASSWORD },
      })
    ).json()
  ).accessToken;
  const auth = { Authorization: 'Bearer ' + token };
  const community = await (
    await request.post('/api/v1/communities', {
      headers: auth,
      data: { name: 'Resumen ' + newbie.username, visibility: 'PUBLIC' },
    })
  ).json();
  await request.post(`/api/v1/forums/${community.forums[0].id}/topics`, {
    headers: auth,
    data: { title: 'Mira esto', body: 'https://bit.ly/x-' + newbie.username },
  });

  await page.goto('/admin');
  const todo = page.getByRole('region', { name: 'Por hacer' });
  const preventive = todo.getByRole('listitem').filter({ hasText: 'Revisión preventiva' });
  await expect(preventive).toBeVisible();
  await expect(preventive).toContainText('Lo más antiguo espera desde');
  await expect(page.getByRole('heading', { name: 'Estado del sistema' })).toBeVisible();
  await expect(
    page.getByRole('heading', { name: /Tendencias de los últimos 30 días/ }),
  ).toBeVisible();
  await expect(page.getByText('Cuentas nuevas')).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-overview.png', fullPage: true });

  await page
    .getByRole('region', { name: /Tendencias/ })
    .screenshot({ path: 'test-results/admin-trends.png' });
  await preventive.getByRole('link', { name: 'Atender: Revisión preventiva' }).click();
  await expect(page).toHaveURL(/\/admin\/reports\?origin=automatic/);
  await expect(page.getByRole('radio', { name: 'Revisión preventiva' })).toBeChecked();
});

test('tablas: ordenar, columnas, exportar y suspender varias cuentas a la vez', async ({
  page,
  request,
}) => {
  const tag = 'blk' + Date.now().toString(36);
  const a = await registerVerified(request, newAccount(tag + 'a'));
  const b = await registerVerified(request, newAccount(tag + 'b'));

  // De la tarjeta del resumen a quiénes son
  await page.goto('/admin');
  await page.getByRole('link', { name: /Equipo sin verificación en dos pasos/ }).click();
  await expect(page).toHaveURL(/staffWithoutMfa=true/);
  await expect(page.getByRole('checkbox', { name: /Equipo sin verificación/ })).toBeChecked();
  await expect(page.getByRole('row').nth(1)).toContainText('@');
  await page.screenshot({ path: 'test-results/staff-without-mfa.png' });

  await page.goto(`/admin/users?q=${tag}`);
  const table = page.getByRole('table');
  await expect(table.getByRole('row')).toHaveCount(3);
  // Orden por email desde la cabecera, guardado en la URL
  await table.getByRole('button', { name: 'Email' }).click();
  await expect(page).toHaveURL(/sort=email,asc/);
  await expect(table.getByRole('row').nth(1)).toContainText(a.email);
  // Ocultar una columna
  await page.getByRole('button', { name: 'Columnas' }).click();
  await page.getByRole('checkbox', { name: 'Id', exact: true }).uncheck();
  await page.keyboard.press('Escape');
  await expect(table.getByRole('columnheader', { name: 'Id', exact: true })).toBeHidden();
  // Exportar CSV
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV' }).click();
  expect((await download).suggestedFilename()).toMatch(/^users-\d{4}-\d{2}-\d{2}\.csv$/);

  // Suspender las dos de golpe y reactivarlas
  await table.getByRole('checkbox', { name: 'Marcar todos los de esta página' }).check();
  await expect(page.getByText('2 marcados')).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-table.png' });
  await page.getByRole('button', { name: 'Suspender' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(page.getByText('2 hechos')).toBeVisible();
  await expect(table.getByText('Suspendida')).toHaveCount(2);
  await table.getByRole('checkbox', { name: 'Marcar @' + b.username }).check();
  await table.getByRole('checkbox', { name: 'Marcar @' + a.username }).check();
  await page.getByRole('button', { name: 'Reactivar' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(table.getByText('Activa')).toHaveCount(2);
});

test('ficha de persona: sesiones, notas y ver como ella en solo lectura', async ({
  page,
  browser,
  request,
}) => {
  const person = await registerVerified(request);
  await request.post('/api/v1/auth/login', {
    data: { identifier: person.email, password: PASSWORD },
  });

  await page.goto(`/admin/users?q=${person.username}`);
  await page.getByRole('row', { name: new RegExp(person.username) }).click();
  await expect(page).toHaveURL(/\/admin\/users\/[0-9a-f-]{36}$/);
  await expect(page.getByRole('heading', { name: '@' + person.username })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Lo que ha hecho' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Cerrar', exact: true }).first()).toBeVisible();

  // Nota interna
  await page.getByLabel('Nueva nota').fill('Escribió al soporte por su colección');
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByText('Escribió al soporte por su colección')).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-person.png', fullPage: true });

  // Ver como esta persona: franja, solo lectura y salir
  await page.getByRole('button', { name: 'Ver como esta persona' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('textbox').fill('Revisar su colección vacía');
  await dialog.getByRole('button', { name: /Confirmar|Aceptar/ }).click();
  const banner = page.getByRole('status').filter({ hasText: 'Estás viendo HobbyCenter como' });
  await expect(banner).toContainText('@' + person.username);
  await expect(banner).toContainText('solo lectura');
  // Lleva al inicio como esa persona: sin acceso al panel
  await expect(page).not.toHaveURL(/\/admin/);
  await page.goto('/admin');
  await expect(page.getByRole('navigation', { name: 'Administración' })).toBeHidden();
  await page.goto('/');
  await expect(page.getByRole('link', { name: 'Explorar' }).first()).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-view-as.png' });
  await banner.getByRole('button', { name: 'Salir' }).click();
  await expect(banner).toBeHidden();
  await expect(page).toHaveURL(/\/admin\/users/);

  // La persona ve el aviso de transparencia
  const own = await browser.newPage();
  await login(own, person);
  await own.goto('/notifications');
  await expect(own.getByText(/El equipo de HobbyCenter ha visto tu cuenta/)).toBeVisible();
});

test('roles: crear un rol personalizado y borrarlo', async ({ page }) => {
  const code = 'E2E' + Date.now().toString(36).toUpperCase();
  await page.goto('/admin/roles');
  await page.getByRole('button', { name: 'Nuevo rol' }).click();
  await page.getByLabel('Código').fill(code);
  await page.getByLabel('Nombre (español)').fill('Soporte E2E');
  await page.getByRole('checkbox', { name: /admin\.user\.read/ }).check();
  await page.getByRole('button', { name: 'Guardar' }).click();
  const panel = page.getByRole('button', { name: new RegExp(code) });
  await expect(panel).toBeVisible();
  await expect(panel).toContainText('Personalizado');
  await panel.click();
  await page.screenshot({ path: 'test-results/admin-roles.png' });
  await page
    .getByRole('region')
    .filter({ hasText: 'admin.user.read' })
    .getByRole('button', { name: 'Borrar' })
    .click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  // Con el diálogo abierto el resto de la página queda fuera del árbol de accesibilidad:
  // se espera a que se cierre y se comprueba en el DOM
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.locator('mat-expansion-panel', { hasText: code })).toHaveCount(0);
});

test('ajustes: formularios por tipo, historial y volver atrás', async ({ page }) => {
  await page.goto('/admin/settings');
  const setting = page.locator('.setting', { hasText: 'Días que una cuenta se considera nueva' });
  const input = setting.getByRole('spinbutton');
  await expect(input).not.toHaveValue('');
  // Sin dar por hecho el valor inicial: se sube uno y se vuelve atrás desde el historial
  const before = await input.inputValue();
  const next = String(Number(before) + 1);
  await input.fill(next);
  await setting.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByText('Cambios guardados')).toBeVisible();
  await setting.getByRole('button', { name: 'Historial' }).click();
  await expect(setting.getByText(`${before} → ${next}`).first()).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-settings.png' });
  await setting.getByRole('button', { name: 'Volver a este valor' }).first().click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(input).toHaveValue(before);
});

test('anuncios: crear uno, verlo en la cabecera y cerrarlo', async ({ page }) => {
  const text = 'Mantenimiento E2E ' + Date.now().toString(36);
  await page.goto('/admin/announcements');
  await page.getByRole('button', { name: 'Nuevo anuncio' }).click();
  await page
    .getByRole('textbox', { name: /Texto del anuncio/ })
    .first()
    .fill(text);
  await page.getByRole('combobox', { name: 'Nivel' }).click();
  await page.getByRole('option', { name: 'Aviso importante' }).click();
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: text })).toContainText('Principal');

  await page.goto('/');
  const banner = page.getByRole('status').filter({ hasText: text });
  await expect(banner).toBeVisible();
  await page.screenshot({ path: 'test-results/announcement-banner.png' });
  await banner.getByRole('button', { name: 'Cerrar el aviso' }).click();
  await expect(banner).toBeHidden();

  // Se borra para no dejarlo en el entorno
  await page.goto('/admin/announcements');
  await page
    .getByRole('listitem')
    .filter({ hasText: text })
    .getByRole('button', { name: 'Borrar' })
    .click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.locator('li', { hasText: text })).toHaveCount(0);
});

test('envíos a grupos: borrador con segmento, recuento, prueba y envío', async ({ page }) => {
  const subject = 'Novedades E2E ' + Date.now().toString(36);
  await page.goto('/admin/broadcasts');
  await page.getByRole('button', { name: 'Nuevo envío' }).click();
  await page
    .getByRole('textbox', { name: /Asunto/ })
    .first()
    .fill(subject);
  await page
    .getByRole('textbox', { name: /Mensaje/ })
    .first()
    .fill('Hay cosas nuevas en el panel');
  await page.getByRole('button', { name: 'Añadir segmento' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Personas: ' })).toBeVisible();
  await page.getByRole('button', { name: 'Guardar borrador' }).click();
  const row = page.getByRole('listitem').filter({ hasText: subject });
  await expect(row).toContainText('Borrador');
  await row.getByRole('button', { name: 'Enviarme una prueba' }).click();
  await expect(page.getByText(/Prueba enviada/)).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-broadcasts.png' });
  await row.getByRole('button', { name: 'Enviar ahora' }).click();
  await expect(page.getByRole('dialog')).toContainText('No se puede deshacer');
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(row).toContainText(/Programado|Enviando|Enviado/);
});

test.describe('acciones rápidas', () => {
  // El service worker respondería antes que la simulación
  test.use({ serviceWorkers: 'block' });

  test('importar noticias, reanudar y desbloquear de un toque @mobile', async ({ page }) => {
    // Sin salir a internet: lo que hacen de verdad lo prueba el backend (ADR-318)
    await page.route('**/api/v1/admin/news-sources/fetch', (r) =>
      r.fulfill({ json: { sources: 3, created: 4, failed: ['Zona Negativa'] } }),
    );
    await page.route('**/api/v1/admin/integrations/resume', (r) =>
      r.fulfill({ json: { started: 0, running: 1, failed: 0 } }),
    );
    await page.goto('/admin');
    const quick = page.locator('hc-admin-quick');
    await quick.getByRole('button', { name: 'Importar noticias' }).click();
    await expect(quick).toContainText('4 noticias nuevas. No responden: Zona Negativa.');
    await quick.getByRole('button', { name: 'Reanudar lo atascado' }).click();
    await expect(quick).toContainText('No había nada atascado. 1 ya estaba importando.');

    await quick.getByRole('button', { name: 'Desbloquear todo en mi cuenta' }).click();
    await expect(quick).toContainText('Tienes todas las funciones, sin límites.');
    await page.screenshot({ path: 'test-results/admin-quick.png' });
    await quick.getByRole('button', { name: 'Volver a mi plan' }).click();
    await expect(
      quick.getByRole('button', { name: 'Desbloquear todo en mi cuenta' }),
    ).toBeVisible();
  });
});
