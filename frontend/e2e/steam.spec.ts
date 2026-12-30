import AxeBuilder from '@axe-core/playwright';
import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * Steam (ADR-133): la vinculación y la actualización se prueban en el backend contra un Steam falso;
 * aquí, la pantalla, con las respuestas de la API puestas a mano (el CI no tiene clave de Steam).
 */
// Las respuestas puestas a mano no llegan si contesta el service worker
test.use({ serviceWorkers: 'block' });

const history = Array.from({ length: 30 }, (_, i) => ({
  day: new Date(Date.UTC(2026, 10, 1 + i)).toISOString().slice(0, 10),
  minutes: i % 3 ? i * 4 : 0,
}));

const LINKED = {
  enabled: true,
  linked: true,
  name: 'JugadorDePrueba',
  profileUrl: 'https://steamcommunity.com/id/prueba/',
  lastSyncAt: '2026-12-01T10:00:00Z',
  autoAdd: false,
  autoStatus: true,
  syncing: false,
  phaseDone: 0,
  phaseTotal: 0,
  stats: {
    games: 3,
    minutes: 12345,
    minutes2Weeks: 90,
    unplayed: 1,
    achievementsUnlocked: 10,
    achievementsTotal: 24,
    perfectGames: 0,
    toAdd: 1,
    notFound: 1,
    inCollection: 0,
    statuses: [{ status: 'PLAYING', games: 1 }],
    history,
  },
};

const GAMES = [
  {
    appId: '620',
    name: 'Portal 2',
    itemId: '01900000-0000-7000-8000-0000000000aa',
    hobby: 'gaming',
    tracked: false,
    status: 'PLAYING',
    minutes: 600,
    minutes2Weeks: 90,
    lastPlayedAt: '2026-11-20T10:00:00Z',
    unlocked: 10,
    achievements: 24,
  },
  {
    appId: '999',
    name: 'Una herramienta con un nombre larguísimo que no cabe en la pantalla de un móvil',
    tracked: false,
    minutes: 0,
    minutes2Weeks: 0,
    unlocked: 0,
    achievements: 0,
  },
];

async function mock(page: Page): Promise<{ added: unknown[]; config: unknown[] }> {
  const calls = { added: [] as unknown[], config: [] as unknown[] };
  await page.route('**/api/v1/me/steam', (r) => {
    const change = r.request().postDataJSON();
    if (change) calls.config.push(change);
    return r.fulfill({ json: { ...LINKED, ...change } });
  });
  await page.route('**/api/v1/me/steam/games?*', (r) =>
    r.fulfill({
      json: { content: GAMES, page: 0, size: 50, totalElements: GAMES.length, totalPages: 1 },
    }),
  );
  await page.route('**/api/v1/me/steam/games/add', (r) => {
    calls.added.push(r.request().postDataJSON());
    return r.fulfill({ json: { added: 1, failed: 0 } });
  });
  await page.route('**/api/v1/me/steam/games/620/achievements', (r) =>
    r.fulfill({
      json: [
        {
          id: 'A',
          name: 'Primeros pasos',
          description: 'Termina la primera zona',
          unlocked: true,
          unlockedAt: '2026-11-20T10:00:00Z',
        },
        { id: 'B', name: 'Todo', unlocked: false },
      ],
    }),
  );
  return calls;
}

test('Steam: estadísticas, logros y poner estado a lo que se marca', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  const calls = await mock(page);
  await page.goto('/steam');
  await expect(page.getByRole('link', { name: 'JugadorDePrueba' })).toBeVisible();
  await expect(page.getByText('Hay 1 juego sin estado en tu seguimiento.')).toBeVisible();
  // Lo que no está en el catálogo no se puede marcar
  await expect(page.getByRole('checkbox', { name: /Una herramienta/ })).toBeDisabled();

  await page.getByRole('button', { name: /Logros de Portal 2: 10 de 24/ }).click();
  await expect(page.getByText('Primeros pasos')).toBeVisible();
  await expect(page.getByText('Por conseguir')).toBeVisible();

  // El estado sigue a lo que se juega, salvo que se quite (ADR-382)
  const follows = page.getByRole('switch', { name: /Pasar a «Jugando»/ });
  await expect(follows).toBeChecked();
  await follows.click();
  await expect(follows).not.toBeChecked();
  expect(calls.config).toEqual([{ autoStatus: false }]);

  const axe = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze();
  expect(axe.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')).toEqual(
    [],
  );
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow).toBeLessThanOrEqual(0);

  // Se ve en qué estado quedará y se puede elegir otro (ADR-353)
  await page.setViewportSize({ width: 320, height: 900 });
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
  ).toBeLessThanOrEqual(0);
  await page.screenshot({ path: 'test-results/steam-320.png', fullPage: true });
  await page.getByRole('button', { name: 'Estado de Portal 2: Jugando' }).click();
  await page.getByRole('menuitem', { name: 'En pausa' }).click();
  await expect(page.getByRole('checkbox', { name: 'Marcar Portal 2' })).toBeChecked();
  await page.getByRole('button', { name: 'Poner estado a 1 marcado' }).click();
  await expect(page.getByText('1 juego con su estado.')).toBeVisible();
  expect(calls.added).toEqual([{ appIds: ['620'], statuses: { '620': 'ON_HOLD' } }]);
});

test('Steam: la vuelta con error lo explica y no deja el código en la dirección', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/steam?steamError=steam-cancelled');
  await expect(page.getByText('cancelaste en Steam')).toBeVisible();
  await expect(page).toHaveURL(/\/steam$/);
});
