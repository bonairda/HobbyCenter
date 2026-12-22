import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { BackService } from './core/navigation/back.service';
import { PressFeedback } from './core/theme/press-feedback';
import { NewVersion } from './core/updates/new-version.service';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  template: '<router-outlet />',
})
export class App {
  constructor() {
    // Sigue el historial desde la primera página (ADR-149)
    inject(BackService);
    // Todo lo que se pulsa responde con un pequeño rebote (ADR-171)
    inject(PressFeedback);
    // Pasa a la versión nueva sin tener que cerrar la app (ADR-226)
    inject(NewVersion).watch();
  }
}
