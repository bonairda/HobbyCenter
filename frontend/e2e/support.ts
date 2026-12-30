import { APIRequestContext, expect, Page } from '@playwright/test';

export const PASSWORD = 'E2e-Password-2026!';
const MAILPIT = process.env['E2E_MAILPIT_URL'] ?? 'http://localhost:8025';

export interface Account {
  username: string;
  email: string;
}

/** Nombre único (las pruebas no dependen de datos previos de la base de datos). */
export function newAccount(prefix = 'e2e'): Account {
  const id = `${prefix}${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`;
  return { username: id, email: `${id}@example.com` };
}

/** Último enlace que contiene `path` enviado a `email`, leído de Mailpit. */
export async function mailLink(
  request: APIRequestContext,
  email: string,
  path: string,
): Promise<string> {
  for (let attempt = 0; attempt < 30; attempt++) {
    const search = await request.get(`${MAILPIT}/api/v1/search`, {
      params: { query: `to:${email}` },
    });
    const messages = (await search.json()).messages ?? [];
    if (messages.length) {
      const message = await (
        await request.get(`${MAILPIT}/api/v1/message/${messages[0].ID}`)
      ).json();
      const match = String(message.Text).match(new RegExp(`https?://\\S*${path}\\S*`));
      if (match) return match[0];
    }
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error(`No email with ${path} for ${email}`);
}

/** Registro y verificación por la API (rápido) para las pruebas que no prueban el registro. */
export async function registerVerified(
  request: APIRequestContext,
  account = newAccount(),
): Promise<Account> {
  const res = await request.post('/api/v1/auth/register', {
    data: {
      email: account.email,
      username: account.username,
      password: PASSWORD,
      language: 'es',
      acceptTerms: true,
    },
  });
  expect(res.status()).toBe(201);
  const link = await mailLink(request, account.email, '/verify-email');
  const token = new URL(link).searchParams.get('token')!;
  expect((await request.post('/api/v1/auth/verify-email', { data: { token } })).ok()).toBeTruthy();
  return account;
}

/** Cabecera con la sesión de una cuenta (sin decir cuál, una nueva), para preguntar a la API (todo exige cuenta, ADR-130). */
export async function memberHeaders(
  request: APIRequestContext,
  member?: Account,
): Promise<{ Authorization: string }> {
  const account = member ?? (await registerVerified(request));
  const res = await request.post('/api/v1/auth/login', {
    data: { identifier: account.email, password: PASSWORD },
  });
  return { Authorization: 'Bearer ' + (await res.json()).accessToken };
}

export async function login(page: Page, account: Account): Promise<void> {
  await page.goto('/login');
  await page.locator('input[formcontrolname="identifier"]').fill(account.email);
  await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
  await page.locator('button[type="submit"]').click();
  await expect(page).not.toHaveURL(/\/login/);
}

/** La cámara es un lienzo con una carta dibujada, en vertical como la de un móvil. */
export async function fakeCamera(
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
          // Con la mesa vacía: se ha retirado la carta
          if ((window as { noCard?: boolean }).noCard) return;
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
          c.fillText('Cuando esta criatura entra, puedes robar una carta.', x + 110, y + 1180);
          c.fillText('Si tu rival descarta su mano, haz 2 de daño cada turno.', x + 110, y + 1240);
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
