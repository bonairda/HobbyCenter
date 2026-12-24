import { watchUnknownIcons } from './unknown-icons';

describe('watchUnknownIcons', () => {
  const page = () => {
    const doc = document.implementation.createHTMLDocument();
    Object.defineProperty(doc, 'fonts', { value: { load: async () => [{}] } });
    return doc;
  };
  const icon = (doc: Document, html: string) => {
    const box = doc.createElement('div');
    box.innerHTML = `<mat-icon>${html}</mat-icon>`;
    doc.body.append(box);
  };
  const full = (doc: Document) => doc.documentElement.classList.contains('icons-full');

  it('loads the whole font only for an icon that is not in the small one', async () => {
    const doc = page();
    watchUnknownIcons(doc, 1);
    icon(doc, 'notifications<span class="mat-badge-content">3</span>');
    icon(doc, ' home ');
    await new Promise((r) => setTimeout(r, 20));
    expect(full(doc)).toBe(false);

    icon(doc, 'some_unused_icon');
    await vi.waitFor(() => expect(full(doc)).toBe(true));
  });
});
