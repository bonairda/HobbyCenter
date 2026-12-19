import { Component, computed, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { AppearanceService } from '../core/theme/appearance.service';
import { NavigationService } from '../core/navigation/navigation.service';

/**
 * Portada para lo que no tiene imagen: las iniciales del título y el icono de su tipo sobre el
 * color del hobby. Llena su contenedor; así ninguna tarjeta ni ficha queda como un cuadro gris
 * (ADR-114).
 */
@Component({
  selector: 'hc-cover-placeholder',
  imports: [MatIconModule],
  template: `
    @if (detail()) {
      <!-- Una carta sin foto se reconoce por su nombre, edición y número (ADR-188) -->
      <span class="name">{{ title() }}</span>
      <mat-icon>{{ icon() || 'style' }}</mat-icon>
      <span class="detail">{{ detail() }}</span>
    } @else {
      <span class="initials">{{ initials() }}</span>
      <mat-icon>{{ icon() || 'category' }}</mat-icon>
    }
  `,
  host: { 'aria-hidden': 'true', '[style.--hc-ph]': 'color()' },
  styles: `
    :host {
      position: absolute;
      inset: 0;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 6%;
      container-type: inline-size;
      background: linear-gradient(
        160deg,
        color-mix(
          in srgb,
          var(--hc-ph, var(--mat-sys-primary)) 22%,
          var(--mat-sys-surface-container)
        ),
        color-mix(
          in srgb,
          var(--hc-ph, var(--mat-sys-primary)) 8%,
          var(--mat-sys-surface-container)
        )
      );
      color: light-dark(
        color-mix(in oklab, var(--hc-ph, var(--mat-sys-primary)) 70%, black),
        color-mix(in oklab, var(--hc-ph, var(--mat-sys-primary)) 55%, white)
      );
      overflow: hidden;
    }
    .initials {
      font-family: 'Plus Jakarta Sans', Roboto, sans-serif;
      font-weight: 700;
      font-size: 32cqi;
      line-height: 1;
      letter-spacing: -0.02em;
    }
    .name,
    .detail {
      max-width: 86%;
      text-align: center;
      overflow-wrap: anywhere;
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 3;
      overflow: hidden;
      line-height: 1.2;
    }
    .name {
      font-family: 'Plus Jakarta Sans', Roboto, sans-serif;
      font-weight: 700;
      font-size: 11cqi;
    }
    .detail {
      font-size: 8cqi;
    }
    mat-icon {
      font-size: 14cqi;
      width: 14cqi;
      height: 14cqi;
      opacity: 0.7;
    }
  `,
})
export class CoverPlaceholder {
  readonly title = input('');
  /** Edición y número, si es una carta. */
  readonly detail = input<string | null | undefined>(null);
  readonly icon = input<string | null | undefined>(null);
  /** Slug del hobby, para su color. */
  readonly hobby = input<string | null | undefined>(null);

  private readonly appearance = inject(AppearanceService);
  private readonly navigation = inject(NavigationService);

  protected readonly color = computed(() => {
    const slug = this.hobby();
    if (!slug) return null;
    const nav = this.navigation.nav().hobbies.find((h) => h.slug === slug);
    return this.appearance.hobbyColor(slug, nav?.color);
  });

  /** Dos iniciales de las palabras con letras (sin artículos cortos ni códigos). */
  protected readonly initials = computed(() => {
    const words = this.title()
      .split(/\s+/)
      .filter((w) => /\p{L}/u.test(w) && (w.length > 2 || /^\p{Lu}/u.test(w)));
    const letters = words.slice(0, 2).map((w) => [...w.replace(/[^\p{L}\p{N}]/gu, '')][0] ?? '');
    return letters.join('').toUpperCase() || '·';
  });
}
