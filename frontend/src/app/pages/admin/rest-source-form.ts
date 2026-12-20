import { Component, effect, inject, input, OnInit, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createIntegration } from '../../api/fn/integrations-controller/create-integration';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { HobbyView } from '../../api/models/hobby-view';
import { problemKey } from '../../core/errors/problem';

interface AttrRow {
  key: string;
  path: string;
}

/**
 * Nueva fuente desde cualquier API REST con JSON, sin tocar código (ADR-065): dónde buscar,
 * dónde está el detalle de cada item y en qué campo de la respuesta está cada dato. Se crea
 * inactiva; después se prueba y se activa en su tarjeta.
 */
@Component({
  selector: 'hc-rest-source-form',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <mat-expansion-panel class="panel">
        <mat-expansion-panel-header>
          <mat-panel-title
            ><mat-icon>add_link</mat-icon>&nbsp;{{ t('admin.rest.title') }}</mat-panel-title
          >
        </mat-expansion-panel-header>
        <p class="muted">{{ t('admin.rest.lead') }}</p>
        <div class="row">
          <mat-form-field class="grow">
            <mat-label>{{ t('admin.rest.name') }}</mat-label>
            <input matInput [(ngModel)]="name" maxlength="100" placeholder="One Piece TCG" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.rest.hobby') }}</mat-label>
            <mat-select [(ngModel)]="hobby" (selectionChange)="loadTypes()">
              @for (h of hobbies(); track h.slug) {
                <mat-option [value]="h.slug">{{ h.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.rest.type') }}</mat-label>
            <mat-select [(ngModel)]="type">
              @for (ct of types(); track ct.code) {
                <mat-option [value]="ct.code">{{ ct.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        </div>
        <mat-form-field class="full">
          <mat-label>{{ t('admin.rest.baseUrl') }}</mat-label>
          <input
            matInput
            type="url"
            [(ngModel)]="rest['baseUrl']"
            placeholder="https://api.ejemplo.com/v1"
          />
        </mat-form-field>
        <div class="row">
          <mat-form-field class="grow">
            <mat-label>{{ t('admin.rest.searchPath') }}</mat-label>
            <input matInput [(ngModel)]="rest['searchPath']" placeholder="/cards?name={query}" />
            <mat-hint>{{ t('admin.rest.searchHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.rest.resultsPath') }}</mat-label>
            <input matInput [(ngModel)]="rest['resultsPath']" placeholder="data" />
          </mat-form-field>
        </div>
        <div class="row">
          <mat-form-field class="grow">
            <mat-label>{{ t('admin.rest.detailPath') }}</mat-label>
            <input matInput [(ngModel)]="rest['detailPath']" placeholder="/cards/{id}" />
            <mat-hint>{{ t('admin.rest.detailHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.rest.detailResultPath') }}</mat-label>
            <input matInput [(ngModel)]="rest['detailResultPath']" placeholder="data" />
          </mat-form-field>
        </div>
        <h3>{{ t('admin.rest.fields') }}</h3>
        <p class="muted">{{ t('admin.rest.fieldsHint') }}</p>
        <div class="row">
          @for (f of fieldKeys; track f) {
            <mat-form-field class="small">
              <mat-label>{{ t('admin.rest.field.' + f) }}</mat-label>
              <input matInput [(ngModel)]="rest[f]" [placeholder]="placeholders[f]" />
            </mat-form-field>
          }
        </div>
        <h3>{{ t('admin.rest.attributes') }}</h3>
        @for (a of attributes; track $index; let i = $index) {
          <div class="row">
            <mat-form-field class="small">
              <mat-label>{{ t('admin.rest.attrKey') }}</mat-label>
              <input matInput [(ngModel)]="a.key" placeholder="rarity" />
            </mat-form-field>
            <mat-form-field class="grow">
              <mat-label>{{ t('admin.rest.attrPath') }}</mat-label>
              <input matInput [(ngModel)]="a.path" placeholder="rarity.name" />
            </mat-form-field>
            <button
              mat-icon-button
              (click)="attributes.splice(i, 1)"
              [attr.aria-label]="t('common.delete')"
            >
              <mat-icon>delete</mat-icon>
            </button>
          </div>
        }
        <button mat-button (click)="attributes.push({ key: '', path: '' })">
          <mat-icon>add</mat-icon>{{ t('admin.rest.addAttribute') }}
        </button>
        <div class="row">
          <mat-form-field class="small">
            <mat-label>{{ t('admin.rest.authHeader') }}</mat-label>
            <input matInput [(ngModel)]="rest['authHeader']" placeholder="X-Api-Key" />
          </mat-form-field>
          <mat-form-field class="small">
            <mat-label>{{ t('admin.rest.authPrefix') }}</mat-label>
            <input matInput [(ngModel)]="rest['authPrefix']" placeholder="Bearer " />
          </mat-form-field>
          <mat-form-field class="grow">
            <mat-label>{{ t('admin.rest.apiKey') }}</mat-label>
            <input matInput type="password" autocomplete="off" [(ngModel)]="apiKey" />
            <mat-hint>{{ t('admin.rest.apiKeyHint') }}</mat-hint>
          </mat-form-field>
        </div>
        <div class="actions">
          <button
            mat-flat-button
            (click)="create()"
            [disabled]="busy() || !name.trim() || !hobby || !type"
          >
            {{ t('admin.rest.create') }}
          </button>
        </div>
      </mat-expansion-panel>
    </ng-container>
  `,
  styles: `
    .panel {
      margin: 16px 0;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
      align-items: center;
    }
    .grow {
      flex: 1;
      min-width: 220px;
    }
    .small {
      width: 200px;
    }
    .full {
      width: 100%;
    }
    .actions {
      display: flex;
      justify-content: flex-end;
    }
  `,
})
export class RestSourceForm implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  readonly created = output<string>();
  /** Hobby que se está mirando: es el que se propone. */
  readonly forHobby = input<string | null>(null);

  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly types = signal<{ code: string; name: string }[]>([]);
  protected readonly busy = signal(false);
  protected name = '';
  protected hobby = '';
  protected type = '';
  protected apiKey = '';
  protected readonly fieldKeys = [
    'idPath',
    'titlePath',
    'imagePath',
    'descriptionPath',
    'releaseDatePath',
    'yearPath',
    'urlPath',
    'popularPath',
  ];
  protected readonly placeholders: Record<string, string> = {
    idPath: 'id',
    titlePath: 'name',
    imagePath: 'images.large',
    descriptionPath: 'text',
    releaseDatePath: 'released',
    yearPath: 'year',
    urlPath: 'url',
    popularPath: '/cards?order=popular',
  };
  protected rest: Record<string, string> = {
    baseUrl: '',
    searchPath: '',
    resultsPath: '',
    detailPath: '',
    detailResultPath: '',
    idPath: '',
    titlePath: '',
    imagePath: '',
    descriptionPath: '',
    releaseDatePath: '',
    yearPath: '',
    urlPath: '',
    popularPath: '',
    authHeader: '',
    authPrefix: '',
  };
  protected attributes: AttrRow[] = [];

  constructor() {
    effect(() => {
      const hobby = this.forHobby();
      untracked(() => {
        if (!hobby || hobby === this.hobby) return;
        this.hobby = hobby;
        this.loadTypes();
      });
    });
  }

  ngOnInit(): void {
    void this.api.invoke(listActiveHobbies, {}).then((h) => this.hobbies.set(h));
  }

  protected loadTypes(): void {
    this.type = '';
    void this.api
      .invoke(getActiveHobby, { slug: this.hobby })
      .then((d) => this.types.set(d.contentTypes.map((c) => ({ code: c.code, name: c.name }))));
  }

  protected async create(): Promise<void> {
    this.busy.set(true);
    const rest: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(this.rest)) {
      if (v.trim()) rest[k] = v.trim();
    }
    const attrs: Record<string, string> = {};
    for (const a of this.attributes) {
      if (a.key.trim() && a.path.trim()) attrs[a.key.trim()] = a.path.trim();
    }
    rest['attributes'] = attrs;
    try {
      const v = await this.api.invoke(createIntegration, {
        body: {
          name: this.name.trim(),
          hobby: this.hobby,
          contentType: this.type,
          rest,
          apiKey: this.apiKey.trim() || undefined,
        },
      });
      this.snack.open(this.i18n.translate('admin.rest.created', { name: v.name }), undefined, {
        duration: 4000,
      });
      this.created.emit(v.code);
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 6000 });
    } finally {
      this.busy.set(false);
    }
  }
}
