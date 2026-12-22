import { DOCUMENT, Injectable, computed, inject, signal } from '@angular/core';
import { AppearanceView } from '../../api/models/appearance-view';

const STORAGE_KEY = 'hc.appearance';

export const ACCENTS = [
  'AZURE',
  'VIOLET',
  'ROSE',
  'GREEN',
  'ORANGE',
  'CYAN',
  'MAGENTA',
  'RED',
  'YELLOW',
] as const;
export const CORNERS = ['SOFT', 'ROUNDED', 'EXTRA'] as const;
export const DENSITIES = ['COMFORTABLE', 'COMPACT'] as const;
export const THEMES = ['VIVID', 'CALM', 'PASTEL', 'RETRO', 'DEEP'] as const;
export const BUTTON_STYLES = ['ICON_TEXT', 'ICON', 'TEXT'] as const;
export const FONT_SIZES = ['SMALL', 'NORMAL', 'LARGE', 'XLARGE'] as const;
export const FONTS = ['DEFAULT', 'READABLE'] as const;
export const BACKGROUNDS = ['GRADIENT', 'PLAIN', 'PATTERN'] as const;
export const LIST_VIEWS = ['GRID', 'LIST', 'COMPACT'] as const;
export const CARD_FIELDS = ['RATING', 'PRICE', 'OWNED', 'TYPE', 'DATE'] as const;
export const CONTRASTS = ['NORMAL', 'HIGH'] as const;
export const COLOR_VISIONS = ['NONE', 'DEUTAN', 'TRITAN'] as const;
export const CARD_SIZES = ['SMALL', 'NORMAL', 'LARGE'] as const;
export const SCREEN_WIDTHS = ['FULL', 'CENTERED'] as const;
/** Bloques del inicio de un hobby que cada persona puede quitar (ADR-201), en su orden. */
export const HOME_BLOCKS = [
  'DASHBOARD',
  'MINE',
  'CONTINUE',
  'QUEUE',
  'SETS',
  'POPULAR',
  'GENRES',
  'UPCOMING',
  'NEWEST',
  'NEWS',
  'COMMUNITIES',
  'PEOPLE',
  'MARKET',
  'RECOMMENDATIONS',
] as const;
export type HomeBlock = (typeof HOME_BLOCKS)[number];
export const MOTIONS = ['SYSTEM', 'REDUCED', 'FULL'] as const;

/** Color de muestra de cada acento (para los selectores). */
export const ACCENT_SWATCH: Record<string, string> = {
  AZURE: '#0061a4',
  VIOLET: '#6750a4',
  ROSE: '#a8305d',
  GREEN: '#2e6c00',
  ORANGE: '#9a4600',
  CYAN: '#006a6a',
  MAGENTA: '#9a25ae',
  RED: '#bb1614',
  YELLOW: '#6d5e00',
};

/** Lo de siempre: la apariencia de quien no ha tocado nada. */
export const DEFAULT_APPEARANCE: AppearanceView = {
  accent: 'AZURE',
  corners: 'ROUNDED',
  density: 'COMFORTABLE',
  theme: 'VIVID',
  buttons: 'ICON_TEXT',
  fontSize: 'NORMAL',
  font: 'DEFAULT',
  background: 'GRADIENT',
  listView: 'GRID',
  cardFields: [...CARD_FIELDS],
  contrast: 'NORMAL',
  colorVision: 'NONE',
  motion: 'SYSTEM',
  hobbyColors: {},
  cardSize: 'NORMAL',
  width: 'FULL',
  hiddenBlocks: [],
  hobbyTabs: {},
};

/** Prefijos de las clases que pone este servicio en {@code <html>} (se quitan al cambiar). */
const PREFIXES = [
  'accent-',
  'corners-',
  'density-',
  'theme-',
  'buttons-',
  'font-size-',
  'font-',
  'bg-',
  'contrast-',
  'cv-',
  'motion-',
  'cards-no-',
  'card-size-',
  'width-',
  'list-',
];

/** Servida por la propia app (ADR-112), sin pedir nada a terceros. */
const READABLE_FONT = 'fonts/atkinson.css';

/**
 * Apariencia personal (Fase 18 y ADR-098): clases en {@code <html>} que cambian las variables de
 * Material 3 y los estilos globales (tema, color, esquinas, densidad, botones, letra, fondo,
 * contraste, daltonismo, animaciones y datos de las tarjetas), y los colores propios de cada
 * hobby. Se guarda en las preferencias de la cuenta y, para arrancar sin parpadeo, en este
 * navegador.
 */
@Injectable({ providedIn: 'root' })
export class AppearanceService {
  private readonly document = inject(DOCUMENT);

  /** Apariencia aplicada ahora mismo (con todos los valores). */
  readonly current = signal<AppearanceView>(DEFAULT_APPEARANCE);
  /** Vista por defecto de las listas. */
  readonly listView = computed(() => this.current().listView);
  private labelsWired = false;

  init(): void {
    let stored: Partial<AppearanceView> | null = null;
    try {
      stored = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? 'null') as Partial<AppearanceView>;
    } catch {
      stored = null;
    }
    this.apply(stored as AppearanceView | null);
  }

  /** Color de un hobby para esta persona: el suyo si lo eligió, si no el del hobby. */
  hobbyColor(slug: string | null | undefined, fallback: string | null | undefined): string | null {
    if (!slug) return fallback ?? null;
    return this.current().hobbyColors?.[slug] ?? fallback ?? null;
  }

  /** ¿Sale este bloque en el inicio de los hobbies? */
  shows(block: HomeBlock): boolean {
    return !this.current().hiddenBlocks.includes(block);
  }

  apply(appearance: Partial<AppearanceView> | null | undefined): void {
    const a = normalize(appearance);
    this.current.set(a);
    const root = this.document.documentElement;
    for (const cls of [...root.classList]) {
      if (PREFIXES.some((p) => cls.startsWith(p))) root.classList.remove(cls);
    }
    const lower = (v: string) => v.toLowerCase().replace(/_/g, '-');
    root.classList.add(
      `accent-${lower(a.accent)}`,
      `corners-${lower(a.corners)}`,
      `density-${lower(a.density)}`,
      `theme-${lower(a.theme)}`,
      `buttons-${lower(a.buttons)}`,
      `font-size-${lower(a.fontSize)}`,
      `font-${lower(a.font)}`,
      `bg-${lower(a.background)}`,
      `contrast-${lower(a.contrast)}`,
      `cv-${lower(a.colorVision)}`,
      `motion-${lower(a.motion)}`,
      `list-${lower(a.listView)}`,
      `card-size-${lower(a.cardSize)}`,
      `width-${lower(a.width)}`,
      ...CARD_FIELDS.filter((f) => !a.cardFields.includes(f)).map((f) => `cards-no-${lower(f)}`),
    );
    if (a.font === 'READABLE') this.loadReadableFont();
    if (a.buttons === 'ICON') this.wireButtonLabels();
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(a));
    } catch {
      // Sin almacenamiento: se aplica igual
    }
  }

  /** La tipografía legible solo se descarga si alguien la elige. */
  private loadReadableFont(): void {
    if (this.document.getElementById('hc-readable-font')) return;
    const link = this.document.createElement('link');
    link.id = 'hc-readable-font';
    link.rel = 'stylesheet';
    link.href = READABLE_FONT;
    this.document.head.appendChild(link);
  }

  /**
   * Con «Solo icono», el texto de cada botón queda oculto a la vista (los lectores de pantalla lo
   * siguen leyendo) y aparece como etiqueta al pasar el ratón o al llegar con el teclado.
   */
  private wireButtonLabels(): void {
    if (this.labelsWired) return;
    this.labelsWired = true;
    const label = (event: Event) => {
      const button = (event.target as Element | null)?.closest?.('.mdc-button');
      if (!button || button.hasAttribute('title')) return;
      const text = button.querySelector('.mdc-button__label')?.textContent?.trim();
      if (text && button.querySelector(':scope > mat-icon, :scope > .mat-icon')) {
        button.setAttribute('title', text);
      }
    };
    this.document.addEventListener('mouseover', label, { passive: true });
    this.document.addEventListener('focusin', label);
  }
}

/** Completa una apariencia guardada (o antigua) con los valores por defecto. */
export function normalize(appearance: Partial<AppearanceView> | null | undefined): AppearanceView {
  const a = { ...DEFAULT_APPEARANCE, ...(appearance ?? {}) } as AppearanceView;
  const pick = <T extends readonly string[]>(value: string, allowed: T, fallback: T[number]) =>
    (allowed as readonly string[]).includes(value) ? value : fallback;
  return {
    accent: pick(a.accent, ACCENTS, 'AZURE'),
    corners: pick(a.corners, CORNERS, 'ROUNDED'),
    density: pick(a.density, DENSITIES, 'COMFORTABLE'),
    theme: pick(a.theme, THEMES, 'VIVID'),
    buttons: pick(a.buttons, BUTTON_STYLES, 'ICON_TEXT'),
    fontSize: pick(a.fontSize, FONT_SIZES, 'NORMAL'),
    font: pick(a.font, FONTS, 'DEFAULT'),
    background: pick(a.background, BACKGROUNDS, 'GRADIENT'),
    listView: pick(a.listView, LIST_VIEWS, 'GRID'),
    cardFields: Array.isArray(a.cardFields)
      ? CARD_FIELDS.filter((f) => a.cardFields.includes(f))
      : [...CARD_FIELDS],
    contrast: pick(a.contrast, CONTRASTS, 'NORMAL'),
    colorVision: pick(a.colorVision, COLOR_VISIONS, 'NONE'),
    motion: pick(a.motion, MOTIONS, 'SYSTEM'),
    hobbyColors: a.hobbyColors && typeof a.hobbyColors === 'object' ? { ...a.hobbyColors } : {},
    cardSize: pick(a.cardSize, CARD_SIZES, 'NORMAL'),
    width: pick(a.width, SCREEN_WIDTHS, 'FULL'),
    hiddenBlocks: Array.isArray(a.hiddenBlocks)
      ? HOME_BLOCKS.filter((b) => a.hiddenBlocks.includes(b))
      : [],
    hobbyTabs: a.hobbyTabs && typeof a.hobbyTabs === 'object' ? { ...a.hobbyTabs } : {},
  };
}
