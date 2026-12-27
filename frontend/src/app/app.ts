import { ApplicationRef, Component, computed, effect, inject, signal } from '@angular/core';
import {
  NavigationEnd,
  NavigationError,
  NavigationStart,
  Router,
  RouterOutlet,
} from '@angular/router';
import { ConnectionService } from './core/network/connection.service';
import { OfflineScreen } from './core/network/offline-screen';
import { BackService } from './core/navigation/back.service';
import { leaveSplash } from './core/splash';
import { StartService } from './core/navigation/start.service';
import { DateFields } from './core/theme/date-fields';
import { PressFeedback } from './core/theme/press-feedback';
import { arriveFromUpdate } from './core/updates/arrival-flag';
import { NewVersion } from './core/updates/new-version.service';
import { Loading } from './shared/loading';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, OfflineScreen, Loading],
  template: `
    <div class="page" [inert]="offline()"><router-outlet /></div>
    @if (changing()) {
      <hc-loading class="changing" floating />
    }
    @if (offline()) {
      <hc-offline-screen />
    }
  `,
  styles: `
    .page {
      display: contents;
    }
    /* La pantalla siguiente tarda en llegar: solo se avisa si se nota la espera */
    .changing {
      position: fixed;
      inset: calc(76px + env(safe-area-inset-top)) 0 auto;
      z-index: 1500;
      animation-delay: 400ms;
    }
  `,
})
export class App {
  private readonly connection = inject(ConnectionService);
  protected readonly offline = this.connection.offline;

  private readonly router = inject(Router);
  private readonly started = signal(false);
  protected readonly changing = computed(
    () => this.started() && !this.offline() && !!this.router.currentNavigation(),
  );

  constructor() {
    this.router.events.subscribe((e) => {
      if (e instanceof NavigationStart) this.connection.opened();
      // La primera pantalla ya está: se va la de carga (ADR-346)
      else if (e instanceof NavigationEnd || e instanceof NavigationError) this.started.set(true);
    });
    effect(() => {
      if (this.started() || this.offline()) leaveSplash(document);
    });
    // Sigue el historial desde la primera página (ADR-149)
    inject(BackService);
    // Con qué pantalla se abre la app y cuál fue el último hobby (ADR-347)
    inject(StartService);
    // Todo lo que se pulsa responde con un pequeño rebote (ADR-171)
    inject(PressFeedback);
    inject(DateFields);
    // Pasa a la versión nueva sin tener que cerrar la app (ADR-226)
    inject(NewVersion).watch();
    // Y si se acaba de pasar a ella, se nota (ADR-311)
    const app = inject(ApplicationRef);
    void arriveFromUpdate(async () =>
      (await import('./core/updates/update-arrival')).showArrival(app),
    );
  }
}
