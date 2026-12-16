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

/** Cabecera con la sesión de una cuenta nueva, para preguntar a la API (todo exige cuenta, ADR-130). */
export async function memberHeaders(
  request: APIRequestContext,
): Promise<{ Authorization: string }> {
  const account = await registerVerified(request);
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
