import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listImportSources } from '../../api/fn/collection-controller/list-import-sources';
import { ImportListSourceView } from '../../api/models/import-list-source-view';
import { FILES } from '../collection/import-hub';

interface PromptSource {
  name: string;
  icon: string;
  link: string[];
  params: Record<string, string>;
}

/** Hobbies en los que ya se ha dicho «Ahora no» (en este navegador). */
const DISMISSED = 'hc.importPrompt.dismissed';

function dismissed(): string[] {
  try {
    const raw = localStorage.getItem(DISMISSED);
    return raw ? (JSON.parse(raw) as string[]) : [];
  } catch {
    return [];
  }
}

/**
 * «¿Ya lo llevas en otra web?» al entrar en un hobby (ADR-167): las webs y apps conocidas de las que
 * se pueden traer los datos de ese hobby, a un toque. Con «Ahora no» deja de salir en ese hobby; la
 * importación sigue en la cabecera del hobby y en «Traer de otras webs».
 */
@Component({
  selector: 'hc-import-prompt',
  imports: [RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @if (visible()) {
      <section class="prompt" *transloco="let t" aria-labelledby="import-prompt-title">
        <mat-icon aria-hidden="true">cloud_download</mat-icon>
        <div class="body">
          <h2 id="import-prompt-title">{{ t('importPrompt.title') }}</h2>
          <div class="sources">
            @for (s of sources(); track s.name) {
              <a mat-button [routerLink]="s.link" [queryParams]="s.params">
                <mat-icon>{{ s.icon }}</mat-icon>{{ s.name }}
              </a>
            }
            <button mat-button type="button" (click)="dismiss()">
              {{ t('importPrompt.notNow') }}
            </button>
          </div>
        </div>
      </section>
    }
  `,
  styles: `
    .prompt {
      display: flex;
      gap: 12px;
      align-items: center;
      padding: 6px 8px 6px 16px;
      margin: 0 0 20px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-low);
      > mat-icon {
        flex: none;
        color: var(--mat-sys-primary);
      }
    }
    .body {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0 12px;
    }
    h2 {
      font: var(--mat-sys-title-small);
      margin: 0;
    }
    .sources {
      flex: 1;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      button {
        margin-left: auto;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    @media (max-width: 599px) {
      .prompt {
        padding: 10px 8px 4px 12px;
      }
      .prompt > mat-icon {
        display: none;
      }
      .sources {
        flex: 1 0 100%;
      }
    }
  `,
})
export class ImportPrompt {
  readonly hobby = input.required<string>();
  private readonly api = inject(Api);
  private readonly lists = signal<ImportListSourceView[]>([]);
  private readonly hidden = signal<string[]>(dismissed());

  protected readonly sources = computed<PromptSource[]>(() => {
    const slug = this.hobby();
    const out: PromptSource[] = [];
    if (slug === 'gaming') {
      out.push({ name: 'Steam', icon: 'sports_esports', link: ['/h/gaming/steam'], params: {} });
    }
    for (const s of this.lists().filter((l) => l.hobby === slug)) {
      out.push({
        name: s.name,
        icon: 'person_search',
        link: ['/h', slug, 'collection', 'import'],
        params: { source: s.code },
      });
    }
    for (const f of FILES.filter((f) => f.hobbies.includes(slug))) {
      if (out.some((o) => o.name === f.name)) continue;
      out.push({
        name: f.name,
        icon: 'upload_file',
        link: ['/h', slug, 'collection', 'import'],
        params: { format: f.format },
      });
    }
    return out;
  });
  protected readonly visible = computed(
    () => this.sources().length > 0 && !this.hidden().includes(this.hobby()),
  );

  constructor() {
    this.api
      .invoke(listImportSources, {})
      .then((s) => this.lists.set(s))
      .catch(() => undefined);
  }

  protected dismiss(): void {
    const next = [...new Set([...this.hidden(), this.hobby()])];
    this.hidden.set(next);
    try {
      localStorage.setItem(DISMISSED, JSON.stringify(next));
    } catch {
      // Sin almacenamiento: se oculta hasta recargar
    }
  }
}
