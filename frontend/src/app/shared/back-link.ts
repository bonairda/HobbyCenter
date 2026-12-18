import { computed, Directive, inject, input, OnInit } from '@angular/core';
import { MatTabGroup } from '@angular/material/tabs';
import { Params, Router } from '@angular/router';
import { BackService, keepOnBack } from '../core/navigation/back.service';

/**
 * Enlace de «volver a…»: si esa página está en el historial, vuelve a ella tal como estaba (filtros,
 * posición); si no, la abre. {@code hcBackWithin}: vale también una página que cuelgue de esa ruta.
 */
@Directive({
  selector: 'a[hcBack]',
  host: { '[attr.href]': 'href()', '(click)': 'go($event)' },
})
export class BackLink {
  private readonly router = inject(Router);
  private readonly back = inject(BackService);
  readonly hcBack = input.required<string | unknown[]>();
  readonly hcBackWithin = input<string>();
  readonly hcBackQuery = input<Params>();

  private readonly commands = computed(() => {
    const to = this.hcBack();
    return Array.isArray(to) ? to : [to];
  });
  protected readonly href = computed(() =>
    this.router.serializeUrl(
      this.router.createUrlTree(this.commands(), { queryParams: this.hcBackQuery() }),
    ),
  );

  protected go(event: MouseEvent): void {
    // Abrir en otra pestaña sigue siendo cosa del navegador
    if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) {
      return;
    }
    event.preventDefault();
    const within = this.hcBackWithin();
    if (!this.back.returnTo(within ?? this.href().split('?')[0], !!within)) {
      void this.router.navigateByUrl(this.href());
    }
  }
}

/** Recuerda la pestaña abierta al volver atrás: {@code <mat-tab-group hcKeepTab>}. */
@Directive({ selector: 'mat-tab-group[hcKeepTab]' })
export class KeepTab implements OnInit {
  private readonly group = inject(MatTabGroup);
  private restored?: number;

  constructor() {
    keepOnBack(
      'tab',
      () => this.group.selectedIndex ?? 0,
      (i) => (this.restored = i),
    );
  }

  ngOnInit(): void {
    const index = this.restored;
    if (!index) return;
    this.group.selectedIndex = index;
    // El grupo no avisa de la pestaña inicial, y algunas cargan sus datos al elegirse
    void Promise.resolve().then(() => this.group.selectedIndexChange.emit(index));
  }
}
