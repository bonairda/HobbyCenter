import { Component, input, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { CollectionItemRef } from '../../api/models/collection-item-ref';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { SmallImage } from '../../shared/small-image';

/** Una carta pequeña al cambiar una expansión (ADR-379): portada entera, número y nombre. */
@Component({
  selector: 'hc-pick-card',
  imports: [CoverPlaceholder, MatIconModule, SmallImage],
  template: `
    <span class="cover">
      @if (item().coverUrl && !broken()) {
        <img
          [src]="item().coverUrl! | smallImage"
          alt=""
          loading="lazy"
          (error)="broken.set(true)"
        />
      } @else {
        <hc-cover-placeholder [title]="item().title" icon="style" [hobby]="item().hobby" />
      }
      @if (picked()) {
        <mat-icon class="check">check</mat-icon>
      }
    </span>
    @if (number() || mark()) {
      <span class="line"
        ><strong>{{ number() }}</strong>
        @if (mark()) {
          <em>{{ mark() }}</em>
        }
      </span>
    }
    <span class="title">{{ item().title }}</span>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
      text-align: left;
    }
    .cover {
      position: relative;
      display: block;
      aspect-ratio: 5 / 7;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
      img {
        display: block;
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .check {
      position: absolute;
      top: 6px;
      left: 6px;
      border-radius: 50%;
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
    }
    .line {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 0 6px;
      margin-top: 4px;
      font: var(--mat-sys-label-medium);
      strong {
        color: var(--mat-sys-primary);
      }
      em {
        font-style: normal;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .title {
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 2;
      overflow: hidden;
      font: var(--mat-sys-body-small);
      overflow-wrap: anywhere;
    }
  `,
})
export class PickCard {
  readonly item = input.required<
    Pick<CollectionItemRef, 'title' | 'hobby'> & { coverUrl?: string }
  >();
  readonly number = input<string | null>(null);
  /** Una palabra junto al número («Añadida»). */
  readonly mark = input('');
  readonly picked = input(false);
  protected readonly broken = signal(false);
}
