import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getInCommon } from '../api/fn/people-controller/get-in-common';
import { InCommonView } from '../api/models/in-common-view';
import { NavigationService } from '../core/navigation/navigation.service';

/** Lo que compartes con una persona, en su perfil: hobbies y cosas que tenéis los dos (ADR-193). */
@Component({
  selector: 'hc-in-common',
  imports: [MatIconModule, RouterLink, TranslocoDirective],
  template: `
    @if (common(); as c) {
      @if (c.hobbies.length) {
        <section *transloco="let t">
          <p>
            <mat-icon aria-hidden="true">join_inner</mat-icon>
            <span
              >{{ t('people.inCommon', { count: c.shared }) }}
              @for (h of c.hobbies; track h.slug; let last = $last) {
                <a [routerLink]="['/h', h.slug]">{{ name(h.slug) }}</a>{{
                  h.shared ? ' (' + h.shared + ')' : ''
                }}{{ last ? '' : ', ' }}
              }
            </span>
          </p>
          @if (c.items.length) {
            <div class="covers">
              @for (i of c.items; track i.id) {
                <a [routerLink]="['/h', i.hobby, 'items', i.id]" [title]="i.title">
                  @if (i.coverUrl) {
                    <img [src]="i.coverUrl" [alt]="i.title" loading="lazy" />
                  } @else {
                    <span>{{ i.title }}</span>
                  }
                </a>
              }
            </div>
          }
        </section>
      }
    }
  `,
  styles: `
    section {
      margin-top: 12px;
    }
    p {
      display: flex;
      gap: 8px;
      align-items: flex-start;
      margin: 0 0 8px;
    }
    .covers {
      display: flex;
      gap: 8px;
      overflow-x: auto;
      a {
        flex: none;
      }
      img,
      span {
        width: 52px;
        height: 72px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface-container);
      }
      span {
        display: block;
        overflow: hidden;
        font: var(--mat-sys-label-small);
        padding: 4px;
        box-sizing: border-box;
      }
    }
  `,
})
export class InCommon {
  private readonly api = inject(Api);
  private readonly navigation = inject(NavigationService);
  readonly username = input.required<string>();
  protected readonly common = signal<InCommonView | null>(null);

  constructor() {
    effect(() => {
      const username = this.username();
      untracked(() => {
        this.common.set(null);
        this.api
          .invoke(getInCommon, { username })
          .then((c) => username === this.username() && this.common.set(c))
          .catch(() => undefined);
      });
    });
  }

  protected name(slug: string): string {
    return this.navigation.nav().hobbies.find((h) => h.slug === slug)?.name ?? slug;
  }
}
