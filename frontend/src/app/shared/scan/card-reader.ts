import { Injectable } from '@angular/core';
import { discard, Shot, shotPicture, shotRules, shotTexts } from './card-shot';
import { cardTextLanguage } from './card-text-language';

/** Con el número («25/198») o el código entero de One Piece («OP01-024») basta (ADR-230). */
const PRINT_NUMBER =
  /\d{1,3}\s?\/\s?\d{2,3}|\b(?:[O0]P|ST|E[B8]|PR[B8])\s?[0-9OILSB]{2}\s?[-–—]\s?[0-9OILSB]{3}/;

/** Lo que se saca de la foto de una carta, todo en el dispositivo (ADR-059). */
@Injectable({ providedIn: 'root' })
export class CardReader {
  /** Prepara el lector de texto (unos megas la primera vez) antes de que haga falta. */
  async warmUp(): Promise<void> {
    const { warmUpOcr } = await import('./ocr');
    await warmUpOcr();
  }

  picture(shot: Shot, quad: number): string | null {
    return shotPicture(shot, shot.quads[quad]);
  }

  rules(shot: Shot, quad: number): HTMLCanvasElement {
    return shotRules(shot, shot.quads[quad]);
  }

  /** El pie, que dice qué impresión es, y el nombre si hace falta. */
  async texts(shot: Shot, quad: number, name: boolean): Promise<{ text: string; footer: string }> {
    const { FOOTER_CONFIDENCE, readable, recognizeText } = await import('./ocr');
    const cuts = shotTexts(shot, shot.quads[quad]);
    try {
      const readName = async () => {
        if (!name) return '';
        const dark = await recognizeText(readable(cuts.name, 1200, 'dark'), undefined, 'block', 0);
        const light = await recognizeText(
          readable(cuts.name, 1200, 'light'),
          undefined,
          'block',
          0,
        );
        return dark + '\n' + light;
      };
      const readFooter = async () => {
        let read = '';
        for (const footer of cuts.footers) {
          const image = readable(footer, 1600);
          read += (await recognizeText(image, undefined, 'block', 1, FOOTER_CONFIDENCE)) + '\n';
          if (PRINT_NUMBER.test(read)) break;
        }
        return read;
      };
      const [text, footer] = await Promise.all([readName(), readFooter()]);
      return { text: clean(text, 2000), footer: clean(footer, 1000) };
    } finally {
      discard(cuts.name, ...cuts.footers);
    }
  }

  async language(image: HTMLCanvasElement): Promise<string | null> {
    const { readable, recognizeText } = await import('./ocr');
    return cardTextLanguage(await recognizeText(readable(image, 1200), undefined, 'block', 1, 40));
  }
}

function clean(text: string, max: number): string {
  return text
    .trim()
    .replace(/\n{2,}/g, '\n')
    .substring(0, max);
}
