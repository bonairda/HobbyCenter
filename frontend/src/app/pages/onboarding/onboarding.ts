import { Component, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { FollowedHobbies } from '../../core/collection/followed-hobbies.service';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatStepperModule } from '@angular/material/stepper';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { followHobby } from '../../api/fn/collection-controller/follow-hobby';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { listFollowedHobbies } from '../../api/fn/collection-controller/list-followed-hobbies';
import { unfollowHobby } from '../../api/fn/collection-controller/unfollow-hobby';
import { updateMySettings } from '../../api/fn/me-controller/update-my-settings';
import { HobbyView } from '../../api/models/hobby-view';
import { OnboardingPicks } from './onboarding-picks';
import { AuthService } from '../../core/auth/auth.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { problemKey } from '../../core/errors/problem';

type PrivacyKey = 'showCollection' | 'showWishlist' | 'showLists';

/**
 * Onboarding (/onboarding): 1) hobbies que sigo, 2) privacidad, 3) «¿Tienes alguno de estos?»: los
 * populares de cada hobby para arrancar la colección de golpe (ADR-081), o escanear y buscar.
 */
@Component({
  selector: 'hc-onboarding',
  imports: [
    OnboardingPicks,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatSlideToggleModule,
    MatStepperModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('onboarding.title') }}</h1>
      <mat-stepper orientation="vertical" [linear]="false" #stepper>
        <mat-step [label]="t('onboarding.hobbies')">
          <p class="lead">{{ t('onboarding.hobbiesLead') }}</p>
          <div class="grid">
            @for (h of hobbies(); track h.slug) {
              <button
                class="hobby"
                [class.on]="followed().includes(h.slug)"
                (click)="toggle(h.slug)"
              >
                <mat-icon [style.color]="h.color">{{ h.icon || 'interests' }}</mat-icon>
                <span>{{ h.name }}</span>
                <mat-icon class="check">{{
                  followed().includes(h.slug) ? 'check_circle' : 'add_circle_outline'
                }}</mat-icon>
              </button>
            }
          </div>
          <button mat-flat-button matStepperNext>{{ t('onboarding.next') }}</button>
        </mat-step>
        <mat-step [label]="t('onboarding.privacy')">
          <p class="lead">{{ t('onboarding.privacyLead') }}</p>
          @for (key of keys; track key) {
            <mat-slide-toggle
              class="toggle"
              [checked]="privacy()[key]"
              (change)="setPrivacy(key, $event.checked)"
            >
              {{ t('settings.privacy.' + key) }}
            </mat-slide-toggle>
          }
          <div class="buttons">
            <button mat-button matStepperPrevious>{{ t('onboarding.back') }}</button>
            <button mat-flat-button (click)="savePrivacy(); stepper.next()">
              {{ t('onboarding.next') }}
            </button>
          </div>
        </mat-step>
        <mat-step [label]="t('onboarding.firstItem')">
          <p class="lead">{{ t('onboarding.picksLead') }}</p>
          @for (slug of followed(); track slug) {
            <hc-onboarding-picks
              [slug]="slug"
              [name]="nameOf(slug)"
              (added)="addedCount.set(addedCount() + 1)"
            />
          } @empty {
            <p class="lead">{{ t('onboarding.pickHobbiesFirst') }}</p>
          }
          <div class="more-ways">
            <span>{{ t('onboarding.otherWays') }}</span>
            <a mat-stroked-button routerLink="/scan"
              ><mat-icon>barcode_scanner</mat-icon>{{ t('onboarding.scan') }}</a
            >
            <a mat-button routerLink="/search">{{ t('onboarding.search') }}</a>
          </div>
          <div class="buttons finish">
            <button mat-flat-button (click)="finish()">
              @if (addedCount()) {
                {{ t('onboarding.finishWith', { count: addedCount() }) }}
              } @else {
                {{ t('onboarding.finish') }}
              }
            </button>
          </div>
        </mat-step>
      </mat-stepper>
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      gap: 8px;
      margin-bottom: 16px;
    }
    .hobby {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 12px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-large);
      cursor: pointer;
      span {
        flex: 1;
        text-align: left;
      }
      &.on {
        border-color: var(--mat-sys-primary);
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
    }
    .toggle {
      display: block;
      margin: 8px 0;
    }
    .more-ways {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin-top: 20px;
      color: var(--mat-sys-on-surface-variant);
    }
    .finish {
      position: sticky;
      bottom: calc(8px + var(--hc-bottom-dock, 0px));
      z-index: 2;
    }
    .buttons {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
      margin-top: 16px;
    }
  `,
})
export class Onboarding implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly followedHobbies = inject(FollowedHobbies);
  private readonly auth = inject(AuthService);
  private readonly navigation = inject(NavigationService);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);

  protected readonly keys: PrivacyKey[] = ['showCollection', 'showWishlist', 'showLists'];
  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly followed = signal<string[]>([]);
  /** Items marcados en el último paso. */
  protected readonly addedCount = signal(0);
  protected readonly privacy = signal({ ...this.auth.me()!.settings.privacy });

  ngOnInit(): void {
    this.api.invoke(listActiveHobbies).then((h) => this.hobbies.set(h.filter((x) => !x.hidden)));
    this.api.invoke(listFollowedHobbies).then((f) => this.followed.set(f.map((h) => h.slug)));
  }

  protected nameOf(slug: string): string {
    return this.hobbies().find((h) => h.slug === slug)?.name ?? slug;
  }

  protected setPrivacy(key: PrivacyKey, value: boolean): void {
    this.privacy.update((p) => ({ ...p, [key]: value }));
  }

  protected toggle(slug: string): void {
    const following = this.followed().includes(slug);
    (following ? this.api.invoke(unfollowHobby, { slug }) : this.api.invoke(followHobby, { slug }))
      .then(() =>
        this.followed.update((f) => (following ? f.filter((s) => s !== slug) : [...f, slug])),
      )
      .catch((e) => this.error(e));
  }

  protected savePrivacy(): void {
    const me = this.auth.me()!;
    this.api
      .invoke(updateMySettings, { body: { ...me.settings, privacy: this.privacy() } })
      .then((settings) => this.auth.me.set({ ...me, settings }))
      .catch((e) => this.error(e));
  }

  protected finish(): void {
    this.navigation.reload();
    void this.followedHobbies.reload();
    this.router.navigate(['/']);
  }

  private error(e: unknown): void {
    this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
