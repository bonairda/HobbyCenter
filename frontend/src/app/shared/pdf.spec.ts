import { describe, expect, it } from 'vitest';
import { fit, Pdf, textWidth, writable } from './pdf';

describe('pdf', () => {
  it('knows what its letter can write', () => {
    expect(writable('Pokémon «Ñandú» 12,50 €')).toBe(true);
    // Los espacios que pone Intl en un importe
    expect(writable('1\u202f234,50\u00a0€')).toBe(true);
    expect(writable('ピカチュウ')).toBe(false);
  });

  it('cuts a text that does not fit', () => {
    expect(fit('Catan', 11, 200)).toBe('Catan');
    const cut = fit('Un nombre larguísimo que no cabe', 11, 60);
    expect(cut.endsWith('…')).toBe(true);
    expect(textWidth(cut, 11)).toBeLessThanOrEqual(60);
  });

  it('writes a file whose index points to each object', async () => {
    const pdf = new Pdf();
    pdf.addPage();
    pdf.text('Colección (1) €', 40, 60, 12);
    pdf.addPage();
    pdf.line(40, 500, 80);
    const image = { bytes: new Uint8Array([0xff, 0xd8, 0xff, 0xd9]), width: 1, height: 1 };
    pdf.image(image, 40, 40, 20, 20);
    pdf.image(image, 40, 80, 20, 20);
    const reader = new FileReader();
    reader.readAsArrayBuffer(pdf.build('日本 · prueba'));
    await new Promise((r) => (reader.onload = r));
    const bytes = new Uint8Array(reader.result as ArrayBuffer);
    const file = [...bytes].map((b) => String.fromCharCode(b)).join('');
    expect(file.startsWith('%PDF-1.4')).toBe(true);
    const start = Number(/startxref\n(\d+)/.exec(file)![1]);
    expect(file.slice(start, start + 4)).toBe('xref');
    const offsets = [...file.slice(start).matchAll(/(\d{10}) 00000 n /g)].map((m) => Number(m[1]));
    offsets.forEach((at, i) => expect(file.slice(at)).toMatch(new RegExp(`^${i + 1} 0 obj`)));
    expect(file).toContain('/Count 2');
    // La misma foto dos veces se guarda una
    expect(file.match(/\/Subtype \/Image/g)).toHaveLength(1);
    expect(file).toContain('<436f6c65636369f36e2028312920' + '80>');
  });
});
