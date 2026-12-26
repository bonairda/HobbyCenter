import { computed, Component, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { listDisputeMessages } from '../../api/fn/marketplace-controller/list-dispute-messages';
import { listDisputes } from '../../api/fn/marketplace-controller/list-disputes';
import { resolveDispute } from '../../api/fn/marketplace-controller/resolve-dispute';
import { DisputeView } from '../../api/models/dispute-view';
import { MessageView } from '../../api/models/message-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { Shipment } from '../../shared/shipment';

/**
 * Disputas del mercado (/admin/disputes): las abiertas, con la conversación de las partes, y
 * su resolución: a favor del vendedor (la venta se da por hecha) o del comprador (se anula).
 * Se avisa a los dos. Con «Ver también las resueltas», las de los últimos 30 días.
 */
import { EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-admin-disputes',
  imports: [
    EmptyState,
    HobbyChips,
    Shipment,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.disputes.title') }}</h1>
      <p class="muted">{{ t('admin.disputes.lead') }}</p>
      <hc-hobby-chips [filter]="filter" />
      <mat-button-toggle-group [value]="all()" (change)="all.set($event.value); load()">
        <mat-button-toggle [value]="false">{{ t('admin.disputes.open') }}</mat-button-toggle>
        <mat-button-toggle [value]="true">{{ t('admin.disputes.withResolved') }}</mat-button-toggle>
      </mat-button-toggle-group>

      @for (d of shown(); track d.id) {
        <mat-card appearance="outlined" class="card">
          <mat-card-content>
            <div class="head">
              <div>
                <a [routerLink]="['/h', d.item.hobby, 'items', d.item.id]"
                  ><strong>{{ d.item.title }}</strong></a
                >
                <div class="muted">
                  {{
                    t('admin.disputes.parties', {
                      seller: d.seller.username,
                      buyer: d.buyer.username,
                    })
                  }}
                  @if (d.amountCents != null) {
                    · {{ d.amountCents / 100 }} {{ d.currency }}
                  }
                  · {{ t('admin.disputes.since') }}
                  {{ d.disputedAt | date: 'medium' : undefined : lang.current() }}
                </div>
              </div>
              @if (d.resolution) {
                <span class="tag">{{ t('admin.disputes.resolution.' + d.resolution) }}</span>
              }
            </div>
            @if (d.resolutionNote) {
              <p class="note">{{ d.resolutionNote }}</p>
            }
            @for (s of d.shipments; track s.role) {
              <div class="sent">
                <span class="muted">{{
                  t('market.shipment.theirs', {
                    username: s.role === 'SELLER' ? d.seller.username : d.buyer.username,
                  })
                }}</span>
                <hc-shipment [shipment]="s" />
              </div>
            }
            <button mat-button (click)="toggleMessages(d)">
              <mat-icon>forum</mat-icon
              >{{
                open() === d.id
                  ? t('admin.disputes.hideMessages')
                  : t('admin.disputes.showMessages')
              }}
            </button>
            @if (open() === d.id) {
              <ul class="messages">
                @for (m of messages(); track m.id) {
                  <li>
                    <strong>{{ m.author.username }}</strong>
                    <span class="muted">{{
                      m.createdAt | date: 'short' : undefined : lang.current()
                    }}</span>
                    <p>{{ m.body }}</p>
                  </li>
                } @empty {
                  <li class="muted">{{ t('admin.disputes.noMessages') }}</li>
                }
              </ul>
            }
            @if (d.status === 'DISPUTED') {
              <div class="resolve">
                <mat-form-field subscriptSizing="dynamic" class="grow">
                  <mat-label>{{ t('admin.disputes.note') }}</mat-label>
                  <input matInput #note maxlength="1000" />
                </mat-form-field>
                <button mat-stroked-button (click)="resolve(d, 'COMPLETED', note.value)">
                  {{ t('admin.disputes.forSeller') }}
                </button>
                <button mat-flat-button (click)="resolve(d, 'CANCELLED', note.value)">
                  {{ t('admin.disputes.forBuyer') }}
                </button>
              </div>
            }
          </mat-card-content>
        </mat-card>
      } @empty {
        @if (disputes()) {
          <hc-empty-state icon="gavel" [title]="t('admin.disputes.empty')" />
        }
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-button-toggle-group {
      margin: 8px 0 16px;
    }
    .card {
      margin-bottom: 12px;
    }
    .head {
      display: flex;
      justify-content: space-between;
      gap: 12px;
      align-items: flex-start;
    }
    .tag {
      font: var(--mat-sys-label-medium);
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .sent {
      margin: 8px 0;
    }
    .note {
      font-style: italic;
    }
    .messages {
      list-style: none;
      padding: 0 0 0 12px;
      border-left: 3px solid var(--mat-sys-outline-variant);
      p {
        margin: 2px 0 8px;
      }
    }
    .resolve {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 12px;
      align-items: center;
      margin-top: 8px;
    }
    .grow {
      flex: 1;
      min-width: 220px;
    }
  `,
})
export class AdminDisputes implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly lang = inject(LanguageService);

  protected readonly disputes = signal<DisputeView[] | null>(null);
  protected readonly filter = hobbyFilter({
    remember: 'admin',
    counts: computed(() => {
      const all = this.disputes();
      return all && tallyBy(all, (d) => d.item.hobby);
    }),
    all: true,
  });
  protected readonly shown = computed(() =>
    this.filter.only(this.disputes() ?? [], (d) => d.item.hobby),
  );
  protected readonly all = signal(false);
  protected readonly open = signal<string | null>(null);
  protected readonly messages = signal<MessageView[]>([]);

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.disputes.set(await this.api.invoke(listDisputes, { all: this.all() }));
  }

  protected async toggleMessages(d: DisputeView): Promise<void> {
    if (this.open() === d.id) {
      this.open.set(null);
      return;
    }
    this.messages.set(await this.api.invoke(listDisputeMessages, { id: d.id }));
    this.open.set(d.id);
  }

  protected async resolve(
    d: DisputeView,
    outcome: 'COMPLETED' | 'CANCELLED',
    note: string,
  ): Promise<void> {
    const key =
      outcome === 'COMPLETED' ? 'admin.disputes.confirmSeller' : 'admin.disputes.confirmBuyer';
    if (!(await this.dialogs.confirm(this.i18n.translate(key, { title: d.item.title })))) return;
    try {
      await this.api.invoke(resolveDispute, {
        id: d.id,
        body: { outcome, note: note.trim() || undefined },
      });
      this.snack.open(this.i18n.translate('admin.disputes.resolved'), undefined, {
        duration: 3000,
      });
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }
}
