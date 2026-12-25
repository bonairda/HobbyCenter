import { Directive, ElementRef, inject, OnDestroy, OnInit, output } from '@angular/core';

/** Cuánto antes de verse se avisa: así lo de abajo ya está cuando se llega. */
const AHEAD = '400px';

/**
 * Avisa una vez cuando queda cerca de la pantalla: `<div (hcNear)="cargar()"></div>`. Para no pedir lo
 * de abajo hasta que se baja (ADR-320).
 */
@Directive({ selector: '[hcNear]' })
export class Near implements OnInit, OnDestroy {
  readonly hcNear = output<void>();
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private observer?: IntersectionObserver;

  ngOnInit(): void {
    if (typeof IntersectionObserver === 'undefined') {
      this.hcNear.emit();
      return;
    }
    this.observer = new IntersectionObserver(
      (seen) => {
        if (!seen.some((e) => e.isIntersecting)) return;
        this.observer?.disconnect();
        this.hcNear.emit();
      },
      // El margen solo cuenta desde lo que se desplaza, que no es la ventana
      { root: this.host.closest('.shell__content'), rootMargin: `0px 0px ${AHEAD}` },
    );
    this.observer.observe(this.host);
  }

  ngOnDestroy(): void {
    this.observer?.disconnect();
  }
}
