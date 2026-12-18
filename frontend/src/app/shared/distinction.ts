import { ItemCardView } from '../api/models/item-card-view';

/** «Foundations · n.º 284», si el item es una carta; vacío si no. */
export function printOf(item: ItemCardView): string {
  const { set, collectorNumber } = item.attributes as { set?: string; collectorNumber?: string };
  return set ? set + (collectorNumber ? ' · n.º ' + collectorNumber : '') : '';
}

/** Lo que distingue a dos con el mismo título: la edición de una carta y el año (ADR-148). */
export function distinction(item: ItemCardView): string {
  const year = item.releaseDate?.substring(0, 4) ?? item.attributes['year'];
  return [printOf(item), year].filter(Boolean).join(' · ');
}
