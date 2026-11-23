import { defineConfig, devices } from '@playwright/test';

/**
 * Pruebas E2E en navegador contra la app completa: frontend (ng serve con el proxy de /api),
 * backend y la infraestructura local (PostgreSQL, S3 y Mailpit de infra/docker-compose.yml).
 * Cada prueba crea sus propias cuentas (registro + verificación leyendo Mailpit).
 *
 * Variables: E2E_BASE_URL (http://localhost:4200) y E2E_MAILPIT_URL (http://localhost:8025).
 * Con E2E_START_SERVER=1 arranca también `npm start`.
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  retries: process.env['CI'] ? 1 : 0,
  reporter: process.env['CI'] ? [['github'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env['E2E_BASE_URL'] ?? 'http://localhost:4200',
    locale: 'es-ES',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'] } },
    { name: 'mobile', use: { ...devices['Pixel 7'] }, grep: /@mobile/ },
  ],
  webServer: process.env['E2E_START_SERVER']
    ? { command: 'npm start', url: 'http://localhost:4200', reuseExistingServer: true, timeout: 180_000 }
    : undefined,
});
