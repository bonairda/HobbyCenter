import { Component, computed, inject, input, linkedSignal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { FollowedHobbies } from '../../core/collection/followed-hobbies.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { ExternalImport } from '../../shared/external-import';

/**
 * Una búsqueda sin nada en el catálogo (ADR-320): se dice de qué hobby es y se busca en sus fuentes, o se
 * propone. Primero los hobbies que se siguen.
 */
@Component({
  selector: 'hc-search-elsewhere',
  imports: [ExternalImport, RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <section *transloco="let t" aria-labelledby="elsewhere-title">
      <h2 id="elsewhere-title">{{ t('search.elsewhere') }}</h2>
      <div class="chips">
        @for (h of hobbies(); track h.slug) {
          <button
            mat-stroked-button
            type="button"
            [class.on]="hobby() === h.slug"
            [attr.aria-pressed]="hobby() === h.slug"
            (click)="hobby.set(h.slug)"
          >
            <mat-icon [style.color]="h.color || null">{{ h.icon || 'interests' }}</mat-icon>{{
              h.name
            }}
          </button>
        }
      </div>
      @if (hobby(); as slug) {
        <hc-external-import [hobby]="slug" [initialQuery]="q()" auto />
        <a
          mat-button
          class="propose"
          [routerLink]="['/h', slug, 'items', 'new']"
          [queryParams]="{ title: q() }"
          ><mat-icon>post_add</mat-icon>{{ t('search.propose', { q: q() }) }}</a
        >
      }
    </section>
  `,
  styles: `
    section {
      max-width: 860px;
      margin: 0 auto;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 0 0 12px;
    }
    .chips {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .on {
      background: var(--mat-sys-secondary-container);
    }
    .propose {
      margin-top: 12px;
      max-width: 100%;
    }
  `,
})
export class SearchElsewhere {
  private readonly navigation = inject(NavigationService);
  private readonly followed = inject(FollowedHobbies);
  readonly q = input.required<string>();
  protected readonly hobbies = computed(() => {
    const mine = this.followed.slugs();
    return this.navigation
      .hobbies()
      .filter((h) => this.navigation.hobbyHas(h.slug, '/catalog'))
      .sort((a, b) => Number(mine.includes(b.slug)) - Number(mine.includes(a.slug)));
  });
  /** Con otra búsqueda se vuelve a elegir. */
  protected readonly hobby = linkedSignal<string, string | null>({
    source: this.q,
    computation: () => null,
  });
}
