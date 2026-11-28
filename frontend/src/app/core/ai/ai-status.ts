import { inject, Injectable, signal } from '@angular/core';
import { Api } from '../../api/api';
import { getAiStatus } from '../../api/fn/ai-controller/get-ai-status';
import { AuthService } from '../auth/auth.service';

export type AiFeature = 'AUTOCOMPLETE' | 'NEWS_SUMMARY';

/**
 * Ayudas de IA (ADR-061): qué funciones están disponibles ahora (proveedor configurado,
 * activadas y con presupuesto) y si el usuario las tiene en su plan (Premium, `ai.assist`).
 */
@Injectable({ providedIn: 'root' })
export class AiStatus {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly features = signal<string[] | null>(null);
  private loading = false;

  /** La función está disponible en el servidor (se pide una vez). */
  available(feature: AiFeature): boolean {
    if (this.features() === null && !this.loading) {
      this.loading = true;
      this.api
        .invoke(getAiStatus, {})
        .then((s) => this.features.set(s.features))
        .catch(() => this.features.set([]));
    }
    return this.features()?.includes(feature) ?? false;
  }

  /** El usuario puede usarla (Premium); si no, se le ofrece mejorar el plan. */
  allowed(): boolean {
    return this.auth.hasFeature('ai.assist');
  }
}
