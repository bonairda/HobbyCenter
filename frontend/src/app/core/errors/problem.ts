import { HttpErrorResponse } from '@angular/common/http';

/** Tipos de problema (RFC 9457) que la UI traduce en public/i18n (errors.*). */
const KNOWN = new Set([
  'network',
  'invalid-credentials',
  'email-not-verified',
  'account-suspended',
  'email-taken',
  'username-taken',
  'invalid-token',
  'wrong-password',
  'rate-limited',
  'validation',
  'forbidden',
  'entitlement-required',
  'cannot-modify-self',
  'version-conflict',
  'registration-closed',
  'slug-taken',
  'code-taken',
  'hobby-not-ready',
  'hobby-active',
  'draft-exists',
  'schema-not-draft',
  'empty-schema',
  'category-has-children',
  'menu-has-children',
  'last-published-type',
  'not-found',
  'invalid-filter',
  'attribute-not-filterable',
  'type-required',
  'hobby-required',
  'invalid-status',
  'invalid-merge',
  'invalid-attributes',
  'unknown-category',
  'unknown-tag',
  'invalid-file',
  'file-too-large',
  'unsupported-file-type',
  'invalid-image',
  'type-not-published',
  'relation-exists',
  'item-not-published',
  'module-disabled',
  'invalid-tracking-status',
  'private-content',
  'wrong-hobby',
  'already-reported',
  'cannot-report-self',
  'report-closed',
  'widget-unavailable',
  'theme-unavailable',
  'empty-dashboard',
  'system-template',
  'integration-credentials-missing',
  'integration-auth-failed',
  'integration-unavailable',
  'integration-inactive',
  'integration-import-failed',
  'job-running',
  'invalid-cron',
  'encryption-key-missing',
  'invalid-credentials-key',
  'user-blocked',
  'cannot-target-self',
  'already-friends',
  'friend-request-exists',
  'oauth-invalid-state',
  'oauth-cancelled',
  'oauth-failed',
  'oauth-email-unverified',
  'oauth-linked-elsewhere',
  'oauth-already-linked',
  'last-login-method',
  'channel-required',
  'community-banned',
  'community-members-only',
  'owner-cannot-leave',
  'cannot-moderate-owner',
  'forum-not-empty',
  'topic-locked',
]);

/** Código corto del error de la API (p.ej. `invalid-credentials`) o `generic`. */
export function problemCode(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) return 'network';
    const type = (error.error as { type?: unknown } | null)?.type;
    if (typeof type === 'string') {
      const code = type.split('/').pop() ?? '';
      return KNOWN.has(code) ? code : 'generic';
    }
    if (error.status === 429) return 'rate-limited';
  }
  return 'generic';
}

/** Clave de traducción para mostrar el error. */
export function problemKey(error: unknown): string {
  return `errors.${problemCode(error)}`;
}
