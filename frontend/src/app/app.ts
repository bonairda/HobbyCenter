import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { BackService } from './core/navigation/back.service';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  template: '<router-outlet />',
})
export class App {
  constructor() {
    // Sigue el historial desde la primera página (ADR-149)
    inject(BackService);
  }
}
