/** Anchos de Helvetica (y de Arial), en milésimas del tamaño, del espacio a «~». */
const WIDTHS = [
  278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556,
  556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556, 1015, 667, 667, 722, 722, 667,
  611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667,
  667, 611, 278, 278, 278, 469, 556, 333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500,
  222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
];
/** Lo que WinAnsi tiene fuera de Latin-1. */
const EXTRA: Record<string, number> = {
  '€': 0x80, '…': 0x85, 'Š': 0x8a, 'Œ': 0x8c, 'Ž': 0x8e, '‘': 0x91, '’': 0x92, '“': 0x93, '”': 0x94,
  '•': 0x95, '–': 0x96, '—': 0x97, '™': 0x99, 'š': 0x9a, 'œ': 0x9c, 'ž': 0x9e, 'Ÿ': 0x9f,
}; // prettier-ignore

function code(char: string): number | null {
  const n = char.codePointAt(0)!;
  return (n >= 0x20 && n < 0x7f) || (n >= 0xa1 && n <= 0xff) ? n : (EXTRA[char] ?? null);
}

/** Los espacios raros (los que pone `Intl` en los importes) son un espacio. */
function clean(text: string): string {
  return text.normalize('NFC').replace(/\s+/g, ' ').trim();
}

/** ¿Se puede escribir con la letra que trae todo lector de PDF? El japonés, por ejemplo, no. */
export function writable(text: string): boolean {
  return [...clean(text)].every((c) => code(c) !== null);
}

export function textWidth(text: string, size: number, bold = false): number {
  let sum = 0;
  for (const c of clean(text)) {
    const base = c.normalize('NFD').charCodeAt(0);
    sum += WIDTHS[base - 32] ?? 600;
  }
  // La negrita es algo más ancha: con esto nunca se sale
  return (sum * size * (bold ? 1.08 : 1)) / 1000;
}

/** El texto, cortado con «…» si no cabe. */
export function fit(text: string, size: number, width: number, bold = false): string {
  const chars = [...clean(text)];
  if (textWidth(chars.join(''), size, bold) <= width) return chars.join('');
  while (chars.length && textWidth(chars.join('') + '…', size, bold) > width) chars.pop();
  return chars.join('').trimEnd() + '…';
}

interface PdfImage {
  bytes: Uint8Array;
  width: number;
  height: number;
}

/**
 * Un PDF de texto, líneas y fotos JPEG (ADR-339), en A4 y con las medidas en puntos desde arriba. Solo lo
 * que hace falta: el texto va con la Helvetica que trae todo lector, así que se puede buscar y pesa poco.
 */
export class Pdf {
  static readonly WIDTH = 595;
  static readonly HEIGHT = 842;
  private readonly pages: { content: string[]; images: Set<number> }[] = [];
  private readonly images: PdfImage[] = [];

  get pageCount(): number {
    return this.pages.length;
  }

  addPage(): void {
    this.pages.push({ content: [], images: new Set() });
  }

  /** @param right hasta dónde llega, en vez de dónde empieza */
  text(
    text: string,
    x: number,
    y: number,
    size: number,
    o: { bold?: boolean; gray?: number; right?: boolean; page?: number } = {},
  ): void {
    const line = clean(text);
    const at = o.right ? x - textWidth(line, size, o.bold) : x;
    const hex = [...line].map((c) => (code(c) ?? 0x3f).toString(16).padStart(2, '0')).join('');
    this.at(o.page).content.push(
      `${o.gray ?? 0} g BT /F${o.bold ? 2 : 1} ${size} Tf ${n(at)} ${n(Pdf.HEIGHT - y)} Td <${hex}> Tj ET`,
    );
  }

  line(x1: number, x2: number, y: number, gray = 0.85): void {
    const h = n(Pdf.HEIGHT - y);
    this.at().content.push(`${gray} G 0.5 w ${n(x1)} ${h} m ${n(x2)} ${h} l S`);
  }

  image(image: PdfImage, x: number, y: number, width: number, height: number): void {
    let id = this.images.indexOf(image);
    if (id < 0) id = this.images.push(image) - 1;
    const page = this.at();
    page.images.add(id);
    page.content.push(
      `q ${n(width)} 0 0 ${n(height)} ${n(x)} ${n(Pdf.HEIGHT - y - height)} cm /I${id} Do Q`,
    );
  }

  build(title: string): Blob {
    const encoder = new TextEncoder();
    const parts: Uint8Array[] = [];
    const offsets: number[] = [];
    let length = 0;
    const put = (...pieces: (string | Uint8Array)[]) => {
      for (const p of pieces) {
        const bytes = typeof p === 'string' ? encoder.encode(p) : p;
        parts.push(bytes);
        length += bytes.length;
      }
    };
    const object = (id: number, ...body: (string | Uint8Array)[]) => {
      offsets[id] = length;
      put(`${id} 0 obj\n`, ...body, '\nendobj\n');
    };
    // 1 catálogo, 2 páginas, 3 y 4 letras, 5 datos; después las fotos y dos por página
    const firstImage = 6;
    const firstPage = firstImage + this.images.length;
    put('%PDF-1.4\n%', new Uint8Array([0xe2, 0xe3, 0xcf, 0xd3]), '\n');
    object(1, '<< /Type /Catalog /Pages 2 0 R >>');
    const kids = this.pages.map((_, i) => `${firstPage + i * 2} 0 R`).join(' ');
    object(2, `<< /Type /Pages /Count ${this.pages.length} /Kids [${kids}] >>`);
    for (const [id, font] of [
      [3, 'Helvetica'],
      [4, 'Helvetica-Bold'],
    ] as const) {
      object(id, `<< /Type /Font /Subtype /Type1 /BaseFont /${font} /Encoding /WinAnsiEncoding >>`);
    }
    const utf16 = [...('\ufeff' + title)]
      .flatMap((c) => c.split(''))
      .map((c) => c.charCodeAt(0).toString(16).padStart(4, '0'))
      .join('');
    object(5, `<< /Title <${utf16}> /Producer (HobbyCenter) >>`);
    this.images.forEach((im, i) =>
      object(
        firstImage + i,
        `<< /Type /XObject /Subtype /Image /Width ${im.width} /Height ${im.height} /ColorSpace /DeviceRGB ` +
          `/BitsPerComponent 8 /Filter /DCTDecode /Length ${im.bytes.length} >>\nstream\n`,
        im.bytes,
        '\nendstream',
      ),
    );
    this.pages.forEach((p, i) => {
      const id = firstPage + i * 2;
      const images = [...p.images].map((im) => `/I${im} ${firstImage + im} 0 R`).join(' ');
      object(
        id,
        `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${Pdf.WIDTH} ${Pdf.HEIGHT}] /Contents ${id + 1} 0 R ` +
          `/Resources << /Font << /F1 3 0 R /F2 4 0 R >> /XObject << ${images} >> >> >>`,
      );
      const content = p.content.join('\n');
      object(id + 1, `<< /Length ${content.length} >>\nstream\n${content}\nendstream`);
    });
    const start = length;
    const count = offsets.length;
    put(`xref\n0 ${count}\n0000000000 65535 f \n`);
    for (let id = 1; id < count; id++) put(`${String(offsets[id]).padStart(10, '0')} 00000 n \n`);
    put(`trailer\n<< /Size ${count} /Root 1 0 R /Info 5 0 R >>\nstartxref\n${start}\n%%EOF\n`);
    return new Blob(parts as BlobPart[], { type: 'application/pdf' });
  }

  private at(page = this.pages.length - 1): { content: string[]; images: Set<number> } {
    return this.pages[page];
  }
}

function n(value: number): string {
  return String(Math.round(value * 100) / 100);
}

/** Una foto, reducida y en JPEG sobre blanco; null si no se puede leer. */
export async function pdfPhoto(
  url: string,
  width: number,
  height: number,
): Promise<PdfImage | null> {
  try {
    // La copia que guardó el navegador al enseñarla puede no servir para leerla: se vuelve a pedir
    const answer = await fetch(url).catch(() => fetch(url, { cache: 'reload' }));
    if (!answer.ok) return null;
    const bitmap = await createImageBitmap(await answer.blob());
    const scale = Math.min(width / bitmap.width, height / bitmap.height, 1);
    const w = Math.max(1, Math.round(bitmap.width * scale));
    const h = Math.max(1, Math.round(bitmap.height * scale));
    return await draw(w, h, 0.72, (g) => g.drawImage(bitmap, 0, 0, w, h));
  } catch {
    return null;
  }
}

/** Un texto que la letra del PDF no tiene (japonés…), dibujado con la del dispositivo. */
export function pdfText(text: string, size: number, width: number): Promise<PdfImage | null> {
  const scale = 3;
  return draw(Math.round(width * scale), Math.round(size * 1.4 * scale), 0.85, (g) => {
    g.fillStyle = '#000';
    g.font = `bold ${size * scale}px sans-serif`;
    g.textBaseline = 'middle';
    g.fillText(text, 0, (size * 1.4 * scale) / 2);
  });
}

async function draw(
  width: number,
  height: number,
  quality: number,
  paint: (g: CanvasRenderingContext2D) => void,
): Promise<PdfImage | null> {
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const g = canvas.getContext('2d');
  if (!g) return null;
  g.fillStyle = '#fff';
  g.fillRect(0, 0, width, height);
  g.imageSmoothingQuality = 'high';
  paint(g);
  const blob = await new Promise<Blob | null>((r) => canvas.toBlob(r, 'image/jpeg', quality));
  return blob && { bytes: new Uint8Array(await blob.arrayBuffer()), width, height };
}
