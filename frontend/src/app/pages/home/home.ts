import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { info } from '../../api/functions';
import { LanguageService } from '../../core/i18n/language.service';

type ApiState =
  | { status: 'loading' }
  | { status: 'up'; version: string; serverTime: string }
  | { status: 'down' };

/** Landing provisional (Fase 1): muestra el estado de conexión con la API. */
@Component({
  selector: 'app-home',
  imports: [DatePipe, MatCardModule, MatIconModule, MatProgressSpinnerModule, TranslocoDirective],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  private readonly apiClient = inject(Api);
  protected readonly language = inject(LanguageService);
  protected readonly api = signal<ApiState>({ status: 'loading' });

  constructor() {
    this.apiClient
      .invoke(info)
      .then((res) => this.api.set({ status: 'up', version: res.version, serverTime: res.serverTime }))
      .catch(() => this.api.set({ status: 'down' }));
  }
}
