import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { BackService } from './core/navigation/back.service';
import { PressFeedback } from './core/theme/press-feedback';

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
  }
}
