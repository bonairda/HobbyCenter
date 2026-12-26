import { DatePipe } from '@angular/common';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { createHostedRaffle } from '../../api/fn/raffle-controller/create-hosted-raffle';
import { createRaffle } from '../../api/fn/raffle-controller/create-raffle';
import { deleteHostedRaffle } from '../../api/fn/raffle-controller/delete-hosted-raffle';
import { deleteRaffle } from '../../api/fn/raffle-controller/delete-raffle';
import { drawRaffle } from '../../api/fn/raffle-controller/draw-raffle';
import { listAdminRaffles } from '../../api/fn/raffle-controller/list-admin-raffles';
import { listHostedRaffles } from '../../api/fn/raffle-controller/list-hosted-raffles';
import { updateHostedRaffle } from '../../api/fn/raffle-controller/update-hosted-raffle';
import { updateRaffle } from '../../api/fn/raffle-controller/update-raffle';
import { AdminRaffleView } from '../../api/models/admin-raffle-view';
import { BroadcastSegment } from '../../api/models/broadcast-segment';
import { HostedRafflesView } from '../../api/models/hosted-raffles-view';
import { RaffleWinnerView } from '../../api/models/raffle-winner-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { I18nInput, I18nText } from '../../shared/i18n-input';
import { localInput, toIso } from '../../shared/local-date';
import { EmptyState } from '../../shared/states';
import { AudienceEditor } from '../admin/audience-editor';
import { RafflePeople } from './raffle-people';
import { RafflePoster } from './raffle-poster';

interface Form {
  id: string | null;
  title: I18nText;
  text: I18nText;
  terms: I18nText;
  image: { id: string; url: string } | null;
  link: string;
  startsAt: string;
  endsAt: string;
  prizes: number;
  popup: boolean;
  autoDraw: boolean;
  published: boolean;
  segments: BroadcastSegment[];
  access: AdminRaffleView['access'];
  people: RaffleWinnerView[];
}

const WEEK = 7 * 24 * 3600_000;

/**
 * Preparar sorteos: los de la administración (/admin/raffles, ADR-323), los de una tienda
 * (/shop/:slug/raffles) y los de una persona con permiso (/raffles/mine, ADR-326). Una tienda o una persona
 * no eligen a quién van ni la ventana de entrada, y sus ganadores salen solos al terminar.
 */
@Component({
  selector: 'hc-raffle-manager',
  imports: [
    AudienceEditor,
    DatePipe,
    EmptyState,
    FormsModule,
    I18nInput,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    RafflePeople,
    RafflePoster,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">{{ t(personal() ? 'raffles.mine' : 'raffles.title') }}</h1>
        @if (!form() && !blocked() && loaded()) {
          <button mat-flat-button (click)="startNew()">
            <mat-icon>add</mat-icon>{{ t('admin.raffles.new') }}
          </button>
        }
      </div>

      @if (blocked(); as why) {
        <p class="blocked" role="status">
          <mat-icon aria-hidden="true">lock</mat-icon>{{ t('raffles.blocked.' + why) }}
        </p>
      }
      @if (form(); as f) {
        <form class="editor" (submit)="$event.preventDefault(); save()">
          <div class="fields">
            <hc-i18n-input [label]="t('admin.raffles.name')" [(value)]="f.title" />
            <hc-i18n-input
              [label]="t('admin.raffles.text')"
              [(value)]="f.text"
              [multiline]="true"
              [required]="false"
            />
            <div class="row">
              <button
                mat-stroked-button
                type="button"
                [disabled]="uploading()"
                (click)="file.click()"
              >
                <mat-icon>add_photo_alternate</mat-icon
                >{{ t(f.image ? 'admin.raffles.changeImage' : 'admin.raffles.image') }}
              </button>
              @if (f.image) {
                <button mat-button type="button" (click)="f.image = null">
                  {{ t('admin.raffles.removeImage') }}
                </button>
              }
              <input #file type="file" accept="image/*" hidden (change)="upload($event, f)" />
            </div>
            <mat-form-field>
              <mat-label>{{ t('admin.raffles.link') }}</mat-label>
              <input matInput name="link" [(ngModel)]="f.link" maxlength="500" />
              <mat-hint>{{ t('admin.raffles.linkHint') }}</mat-hint>
            </mat-form-field>
            <div class="dates">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('admin.announcements.startsAt') }}</mat-label>
                <input matInput type="datetime-local" name="startsAt" [(ngModel)]="f.startsAt" />
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('admin.announcements.endsAt') }}</mat-label>
                <input
                  matInput
                  type="datetime-local"
                  name="endsAt"
                  required
                  [(ngModel)]="f.endsAt"
                />
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('admin.raffles.prizes') }}</mat-label>
                <input
                  matInput
                  type="number"
                  name="prizes"
                  min="1"
                  max="100"
                  [(ngModel)]="f.prizes"
                />
              </mat-form-field>
            </div>
            <mat-radio-group
              class="access"
              name="access"
              [(ngModel)]="f.access"
              [attr.aria-label]="t('raffles.who')"
            >
              <strong>{{ t('raffles.who') }}</strong>
              @for (a of accesses; track a) {
                <mat-radio-button [value]="a">{{ t('raffles.access.' + a) }}</mat-radio-button>
              }
            </mat-radio-group>
            @if (f.access === 'SELECTED') {
              <hc-raffle-people [(people)]="f.people" />
            } @else if (!hosted()) {
              <hc-audience-editor [(segments)]="f.segments" />
            }
            <hc-i18n-input
              class="terms"
              [label]="t('raffles.terms')"
              [(value)]="f.terms"
              [multiline]="true"
              [required]="hosted()"
            />
            @if (!hosted()) {
              <mat-checkbox [(ngModel)]="f.popup" name="popup">{{
                t('admin.raffles.popup')
              }}</mat-checkbox>
              <mat-checkbox [(ngModel)]="f.autoDraw" name="autoDraw">{{
                t('admin.raffles.autoDraw')
              }}</mat-checkbox>
            } @else {
              <p class="muted">{{ t('raffles.auto') }}</p>
            }
            <mat-checkbox [(ngModel)]="f.published" name="published">{{
              t('admin.raffles.published')
            }}</mat-checkbox>
            <div class="save-bar">
              <button mat-flat-button type="submit" [disabled]="!ready(f)">
                {{ t('common.save') }}
              </button>
              <button mat-button type="button" (click)="form.set(null)">
                {{ t('common.cancel') }}
              </button>
            </div>
          </div>
          <aside [attr.aria-label]="t('admin.raffles.preview')">
            <hc-raffle-poster
              [title]="f.title[lang.current()] || f.title['es'] || t('admin.raffles.name')"
              [text]="f.text[lang.current()] || f.text['es'] || ''"
              [image]="f.image?.url"
            />
            <span class="go">{{ t('raffles.go') }}</span>
          </aside>
        </form>
      }

      <ul class="list">
        @for (r of items(); track r.id) {
          <li>
            <span class="state" [class.on]="r.state === 'OPEN'">{{
              t('admin.raffles.states.' + r.state)
            }}</span>
            <div class="grow">
              <strong>{{ r.title[lang.current()] || r.title['es'] }}</strong>
              @if (!hosted() && r.host; as host) {
                <a class="muted" [routerLink]="host.url">{{
                  t('raffles.by', { name: host.name })
                }}</a>
              }
              <span class="muted">
                {{ r.startsAt | date: 'short' : undefined : lang.current() }} →
                {{ r.endsAt | date: 'short' : undefined : lang.current() }} ·
                {{ t('raffles.entries', { count: r.entries }) }}
                @if (r.access !== 'OPEN') {
                  · {{ t('raffles.access.' + r.access) }}
                }
                @if (r.popup) {
                  · {{ t('admin.raffles.seen', { count: r.seen }) }}
                }
              </span>
              @if (r.winners.length) {
                <span class="winners">
                  {{ t('raffles.winners') }}
                  @for (w of r.winners; track w.username) {
                    <a [routerLink]="['/u', w.username]">{{ w.displayName }}</a>
                  }
                </span>
              }
            </div>
            <span class="buttons">
              @if (r.state === 'ENDED' && !hosted()) {
                <button mat-flat-button (click)="draw(r)">{{ t('admin.raffles.draw') }}</button>
              }
              @if (r.state !== 'DRAWN' && !blocked()) {
                <button mat-button (click)="edit(r)">{{ t('common.edit') }}</button>
              }
              @if (r.state !== 'DRAWN' || !hosted()) {
                <button mat-button class="danger" (click)="remove(r)">
                  {{ t('common.delete') }}
                </button>
              }
            </span>
          </li>
        } @empty {
          <li [hidden]="!loaded() || !!blocked() || !!form()">
            <hc-empty-state icon="redeem" [title]="t('admin.raffles.empty')" />
          </li>
        }
      </ul>
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 12px;
      align-items: flex-start;
    }
    .blocked {
      display: flex;
      align-items: center;
      gap: 10px;
      max-width: 1100px;
      margin: 0 0 16px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-high);
      mat-icon {
        flex: none;
      }
    }
    .editor {
      display: grid;
      grid-template-columns: minmax(0, 1fr) minmax(0, 340px);
      gap: 24px;
      align-items: start;
      max-width: 1100px;
      padding: 16px;
      margin-bottom: 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      @media (max-width: 959px) {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .fields {
      display: flex;
      flex-direction: column;
    }
    .terms {
      margin-top: 16px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-bottom: 16px;
    }
    .access {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0 12px;
      margin: 4px 0;
      strong {
        flex-basis: 100%;
        font: var(--mat-sys-title-small);
      }
    }
    .dates {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(190px, 100%), 1fr));
      gap: 12px;
      margin: 8px 0;
    }
    aside {
      display: flex;
      flex-direction: column;
      padding-bottom: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-high);
      overflow: hidden;
    }
    .go {
      align-self: flex-end;
      margin: 16px 20px 0;
      padding: 8px 16px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      font: var(--mat-sys-label-large);
    }
    .list {
      display: grid;
      gap: 8px;
      list-style: none;
      margin: 0;
      padding: 0;
      max-width: 1100px;
      li {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 8px 12px;
        padding: 10px 14px;
        border: 1px solid var(--mat-sys-outline-variant);
        border-radius: var(--hc-radius);
        background: var(--mat-sys-surface-container-low);
      }
    }
    .grow {
      flex: 1 1 240px;
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
    }
    .muted {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .winners {
      display: flex;
      flex-wrap: wrap;
      gap: 2px 8px;
    }
    .state {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-highest);
      &.on {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
    }
    .buttons {
      margin-left: auto;
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class RaffleManager {
  /** La tienda, en /shop/:slug/raffles. */
  readonly slug = input<string>();
  /** Lo dice la ruta: son los de una tienda o una persona, no los de la administración. */
  readonly hosted = input(false);
  protected readonly personal = computed(() => this.hosted() && !this.slug());
  private readonly who = viewChild(AudienceEditor);
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);

  protected readonly items = signal<AdminRaffleView[]>([]);
  protected readonly form = signal<Form | null>(null);
  protected readonly uploading = signal(false);
  protected readonly accesses: AdminRaffleView['access'][] = ['OPEN', 'PREMIUM', 'SELECTED'];
  protected readonly loaded = signal(false);
  /** Por qué no puede organizar sorteos; null, si puede. */
  protected readonly blocked = signal<HostedRafflesView['blocked'] | null>(null);

  constructor() {
    effect(() => {
      this.slug();
      untracked(() => {
        this.form.set(null);
        this.load();
      });
    });
  }

  private load(): void {
    (this.hosted()
      ? this.api.invoke(listHostedRaffles, { shop: this.slug() }).then((h) => {
          this.blocked.set(h.blocked ?? null);
          return h.raffles;
        })
      : this.api.invoke(listAdminRaffles)
    )
      .then((r) => {
        this.items.set(r);
        this.loaded.set(true);
      })
      .catch((e) => this.error(e));
  }

  protected ready(f: Form): boolean {
    return (
      !!f.title['es']?.trim() &&
      !!f.endsAt &&
      !this.uploading() &&
      (f.access !== 'SELECTED' || !f.published || f.people.length > 0) &&
      (this.hosted() ? !f.published || !!f.terms['es']?.trim() : (this.who()?.valid() ?? true))
    );
  }

  protected startNew(): void {
    this.form.set({
      id: null,
      title: {},
      text: {},
      terms: {},
      image: null,
      link: '',
      startsAt: localInput(new Date().toISOString()),
      endsAt: localInput(new Date(Date.now() + WEEK).toISOString()),
      prizes: 1,
      popup: true,
      autoDraw: false,
      published: false,
      segments: [],
      access: 'OPEN',
      people: [],
    });
  }

  protected edit(r: AdminRaffleView): void {
    this.form.set({
      id: r.id,
      title: { ...r.title },
      text: { ...r.text },
      terms: { ...r.terms },
      image: r.imageId ? { id: r.imageId, url: r.imageUrl ?? '' } : null,
      link: r.link ?? '',
      startsAt: localInput(r.startsAt),
      endsAt: localInput(r.endsAt),
      prizes: r.prizes,
      popup: r.popup,
      autoDraw: r.autoDraw,
      published: r.published,
      segments: r.segments,
      access: r.access,
      people: r.people,
    });
  }

  protected upload(event: Event, f: Form): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.uploading.set(true);
    this.api
      .invoke(uploadFile, { purpose: 'BANNER', body: { file } })
      .then((u) => (f.image = { id: u.id, url: u.url }))
      .catch((e) => this.error(e))
      .finally(() => this.uploading.set(false));
  }

  protected save(): void {
    const f = this.form();
    if (!f) return;
    const body = {
      title: f.title,
      text: f.text,
      terms: f.terms,
      imageId: f.image?.id,
      link: f.link.trim() || undefined,
      startsAt: toIso(f.startsAt),
      endsAt: toIso(f.endsAt),
      prizes: f.prizes,
      popup: f.popup,
      autoDraw: f.autoDraw,
      published: f.published,
      segments: f.access === 'SELECTED' ? [] : f.segments,
      access: f.access,
      people: f.access === 'SELECTED' ? f.people.map((p) => p.username) : [],
    };
    const hosted = this.hosted();
    (f.id
      ? this.api.invoke(hosted ? updateHostedRaffle : updateRaffle, { id: f.id, body })
      : hosted
        ? this.api.invoke(createHostedRaffle, { shop: this.slug(), body })
        : this.api.invoke(createRaffle, { body })
    )
      .then(() => {
        this.form.set(null);
        this.say('common.saved');
        this.load();
      })
      .catch((e) => this.error(e));
  }

  protected async draw(r: AdminRaffleView): Promise<void> {
    const text = this.i18n.translate('admin.raffles.drawConfirm', { count: r.entries });
    if (!(await this.dialogs.confirm(text))) return;
    this.api
      .invoke(drawRaffle, { id: r.id })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  protected async remove(r: AdminRaffleView): Promise<void> {
    const text = this.i18n.translate('admin.raffles.deleteConfirm');
    if (!(await this.dialogs.confirm(text, { danger: true }))) return;
    this.api
      .invoke(this.hosted() ? deleteHostedRaffle : deleteRaffle, { id: r.id })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.say(problemKey(e));
  }

  private say(key: string): void {
    this.snack.open(this.i18n.translate(key), undefined, { duration: 4000 });
  }
}
