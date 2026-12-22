import { ScanEntry, TradeSide } from '../../shared/scan/card-scans.service';
import { draft, DraftLine } from './ledger-lines';

/** Lo que hay encima de la mesa en el modo feria (ADR-227). */
export interface FairDraft {
  given: DraftLine[];
  received: DraftLine[];
  cashGiven: number | null;
  cashReceived: number | null;
  person: string;
  place: string;
  /** El día del sitio: al siguiente ya no vale. */
  day: string;
  side: TradeSide;
  auto: boolean;
}

export function emptyDraft(day: string): FairDraft {
  return {
    given: [],
    received: [],
    cashGiven: null,
    cashReceived: null,
    person: '',
    place: '',
    day,
    side: 'GIVEN',
    auto: false,
  };
}

/** Lo que se quedó a medias en este móvil: sin cobertura o con la app cerrada no se pierde. */
export function restoreDraft(key: string, day: string): FairDraft {
  const empty = emptyDraft(day);
  try {
    const was = JSON.parse(localStorage.getItem(key) ?? '{}') as Partial<FairDraft>;
    return {
      ...empty,
      ...was,
      given: (was.given ?? []).map((l) => draft(l)),
      received: (was.received ?? []).map((l) => draft(l)),
      place: was.day === day ? (was.place ?? '') : '',
      day,
    };
  } catch {
    return empty;
  }
}

export function keepDraft(key: string, value: FairDraft): void {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // Sin almacenamiento, solo mientras está abierta
  }
}

/** Una carta escaneada, como línea; sin idioma leído, el de siempre. */
export function lineOf(e: ScanEntry, usual: string | null): DraftLine | null {
  if (!e.card) return null;
  return draft({
    scan: e.id,
    itemId: e.card.id,
    title: e.card.title,
    detail: e.card.detail,
    coverUrl: e.card.coverUrl,
    card: true,
    language: e.language ?? usual,
  });
}
