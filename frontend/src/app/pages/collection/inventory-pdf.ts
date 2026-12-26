import { InventoryLineView } from '../../api/models/inventory-line-view';
import { InventoryView } from '../../api/models/inventory-view';
import { cardLanguageName } from '../../shared/card-language';
import { money } from '../../shared/money';
import { fit, Pdf, pdfPhoto, pdfText, writable } from '../../shared/pdf';

const LEFT = 40;
const RIGHT = Pdf.WIDTH - 40;
const BOTTOM = Pdf.HEIGHT - 50;
const ROW = 58;
const TEXT = LEFT + 48;
const VALUE = RIGHT - 90;
/** Van primero las más valiosas: a partir de aquí, sin foto, o el fichero no habría quien lo mandara. */
const PHOTOS = 1000;
const AT_ONCE = 8;
/** Hay webs que no dejan leer sus imágenes: tras unas cuantas, no se les pide ninguna más. */
const GIVE_UP = 5;

type Say = (key: string, params?: Record<string, unknown>) => string;

/** El inventario de un hobby en PDF (ADR-339): foto, estado, copias y valor de cada cosa, y el total. */
export async function inventoryPdf(
  data: InventoryView,
  o: { hobby: string; person: string; lang: string; say: Say },
): Promise<Blob> {
  const { say, lang } = o;
  const day = (d: Date) => new Intl.DateTimeFormat(lang, { dateStyle: 'long' }).format(d);
  const today = day(new Date());
  const title = say('inventory.title', { hobby: o.hobby });
  const failed = new Map<string, number>();
  const photos = await inBatches(data.lines.slice(0, PHOTOS), async (l) => {
    if (!l.photoUrl) return null;
    const { host } = new URL(l.photoUrl, location.origin);
    if ((failed.get(host) ?? 0) >= GIVE_UP) return null;
    const photo = await pdfPhoto(l.photoUrl, 114, 150);
    if (!photo) failed.set(host, (failed.get(host) ?? 0) + 1);
    return photo;
  });
  const pdf = new Pdf();
  pdf.addPage();
  pdf.text(fit(title, 20, RIGHT - LEFT, true), LEFT, 60, 20, { bold: true });
  pdf.text(fit(`${o.person} · ${today}`, 10, RIGHT - LEFT), LEFT, 78, 10, { gray: 0.4 });
  pdf.text(money(data.valueCents, data.currency, lang), LEFT, 112, 18, { bold: true });
  const facts = [say('inventory.copies', { count: data.copies })];
  if (data.unvalued) facts.push(say('inventory.unvalued', { count: data.unvalued }));
  pdf.text(facts.join(' · '), LEFT, 128, 10, { gray: 0.4 });
  let y = 146;
  for (const [i, l] of data.lines.entries()) {
    if (y + ROW > BOTTOM) {
      pdf.addPage();
      y = 40;
    }
    pdf.line(LEFT, RIGHT, y);
    const photo = photos[i];
    if (photo) {
      const scale = Math.min(38 / photo.width, 50 / photo.height);
      const w = photo.width * scale;
      const h = photo.height * scale;
      pdf.image(photo, LEFT + (38 - w) / 2, y + 4 + (50 - h) / 2, w, h);
    }
    const width = VALUE - TEXT - 10;
    if (writable(l.title)) {
      pdf.text(fit(l.title, 11, width, true), TEXT, y + 17, 11, { bold: true });
    } else {
      const drawn = await pdfText(l.title, 11, width);
      if (drawn) pdf.image(drawn, TEXT, y + 6, width, 15.4);
    }
    pdf.text(fit(about(l, say, lang), 9, width), TEXT, y + 31, 9, { gray: 0.35 });
    pdf.text(fit(bought(l, say, lang), 9, width), TEXT, y + 44, 9, { gray: 0.35 });
    pdf.text(
      l.valueCents == null ? '–' : money(l.valueCents, data.currency, lang),
      RIGHT,
      y + 17,
      11,
      { bold: true, right: true },
    );
    pdf.text(`× ${l.quantity}`, RIGHT, y + 31, 9, { gray: 0.35, right: true });
    y += ROW;
  }
  for (let p = 0; p < pdf.pageCount; p++) {
    const foot = Pdf.HEIGHT - 28;
    pdf.text(say('inventory.note', { day: today }), LEFT, foot, 8, { gray: 0.45, page: p });
    pdf.text(`${p + 1} / ${pdf.pageCount}`, RIGHT, foot, 8, { gray: 0.45, right: true, page: p });
  }
  return pdf.build(title);
}

function about(l: InventoryLineView, say: Say, lang: string): string {
  return [
    l.detail,
    l.condition && say('itemActions.conditions.' + l.condition),
    ...l.languages.map((c) => cardLanguageName(c, lang)),
    ...l.grades,
  ]
    .filter(Boolean)
    .join(' · ');
}

function bought(l: InventoryLineView, say: Say, lang: string): string {
  return [
    l.paidCents != null &&
      say('inventory.paid', { price: money(l.paidCents, l.paidCurrency ?? 'EUR', lang) }),
    l.acquiredAt &&
      new Intl.DateTimeFormat(lang, { dateStyle: 'medium' }).format(new Date(l.acquiredAt)),
    l.location,
  ]
    .filter(Boolean)
    .join(' · ');
}

async function inBatches<T, R>(all: T[], work: (item: T) => Promise<R>): Promise<R[]> {
  const out: R[] = [];
  for (let i = 0; i < all.length; i += AT_ONCE)
    out.push(...(await Promise.all(all.slice(i, i + AT_ONCE).map(work))));
  return out;
}
