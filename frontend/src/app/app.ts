import { ApplicationRef, Component, inject } from '@angular/core';
import { NavigationStart, Router, RouterOutlet } from '@angular/router';
import { ConnectionService } from './core/network/connection.service';
import { OfflineScreen } from './core/network/offline-screen';
import { BackService } from './core/navigation/back.service';
import { DateFields } from './core/theme/date-fields';
import { PressFeedback } from './core/theme/press-feedback';
import { arriveFromUpdate } from './core/updates/arrival-flag';
import { NewVersion } from './core/updates/new-version.service';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, OfflineScreen],
  template: `
    <div class="page" [inert]="offline()"><router-outlet /></div>
    @if (offline()) {
      <hc-offline-screen />
    }
  `,
  styles: `
    .page {
      display: contents;
    }
  `,
})
export class App {
  private readonly connection = inject(ConnectionService);
  protected readonly offline = this.connection.offline;

  constructor() {
    inject(Router).events.subscribe((e) => {
      if (e instanceof NavigationStart) this.connection.opened();
    });
    // Sigue el historial desde la primera página (ADR-149)
    inject(BackService);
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
