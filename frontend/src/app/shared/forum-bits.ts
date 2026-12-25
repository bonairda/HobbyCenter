import { Component, inject, input, output, Pipe, PipeTransform } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../core/i18n/language.service';

/** «hace 5 min», «ayer», «hace 3 días»… en el idioma del usuario (más de 30 días: la fecha). */
@Pipe({ name: 'ago', pure: false })
export class AgoPipe implements PipeTransform {
  private readonly lang = inject(LanguageService);

  transform(value: string | Date | null | undefined): string {
    if (!value) return '';
    const date = typeof value === 'string' ? new Date(value) : value;
    const seconds = Math.round((date.getTime() - Date.now()) / 1000);
    const abs = Math.abs(seconds);
    const rtf = new Intl.RelativeTimeFormat(this.lang.current(), { numeric: 'auto' });
    if (abs < 45) return rtf.format(0, 'second');
    if (abs < 3600) return rtf.format(Math.round(seconds / 60), 'minute');
    if (abs < 86_400) return rtf.format(Math.round(seconds / 3600), 'hour');
    if (abs < 30 * 86_400) return rtf.format(Math.round(seconds / 86_400), 'day');
    return date.toLocaleDateString(this.lang.current(), {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    });
  }
}

/**
 * Voto de un mensaje (ADR-079): flecha arriba, puntuación y flecha abajo. Pulsar el voto que ya
 * tienes lo quita. Sin permiso para votar se ve la puntuación sin botones activos.
 */
@Component({
  selector: 'hc-vote',
  imports: [MatIconModule, TranslocoDirective],
  template: `
    <div class="vote" [class.up]="myVote() === 1" [class.down]="myVote() === -1" *transloco="let t">
      <button
        type="button"
        [disabled]="!canVote()"
        (click)="vote.emit(myVote() === 1 ? 0 : 1)"
        [attr.aria-pressed]="myVote() === 1"
        [attr.aria-label]="t('community.voteUp')"
      >
        <mat-icon>arrow_upward</mat-icon>
      </button>
      <span class="score" [attr.aria-label]="t('community.score', { count: score() })">{{
        score()
      }}</span>
      <button
        type="button"
        [disabled]="!canVote()"
        (click)="vote.emit(myVote() === -1 ? 0 : -1)"
        [attr.aria-pressed]="myVote() === -1"
        [attr.aria-label]="t('community.voteDown')"
      >
        <mat-icon>arrow_downward</mat-icon>
      </button>
    </div>
  `,
  styles: `
    .vote {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      padding: 2px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
    }
    button {
      all: unset;
      cursor: pointer;
      width: 30px;
      height: 30px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      color: var(--mat-sys-on-surface-variant);
      &:hover:not(:disabled),
      &:focus-visible {
        background: var(--mat-sys-surface-container-highest);
      }
      &:disabled {
        cursor: default;
        opacity: 0.45;
      }
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .score {
      min-width: 22px;
      text-align: center;
      font: var(--mat-sys-label-large);
      font-weight: 700;
    }
    .up {
      background: color-mix(in srgb, var(--mat-sys-primary) 16%, transparent);
      .score,
      button:first-child {
        color: var(--mat-sys-primary);
      }
    }
    .down {
      background: color-mix(in srgb, var(--mat-sys-error) 14%, transparent);
      .score,
      button:last-child {
        color: var(--mat-sys-error);
      }
    }
  `,
})
export class VoteControl {
  readonly score = input(0);
  readonly myVote = input(0);
  readonly canVote = input(false);
  readonly vote = output<-1 | 0 | 1>();
}
