import { loadIcons } from './icon-font';
import { ICON_NAMES } from './icon-names';

/** La letra entera, de más de 1 MB: solo si sale un icono que no está en la recortada (ADR-281). */
const FULL_FONT = "24px 'Material Symbols Outlined Variable'";

/** Un icono elegido en administración puede no estar en la letra recortada: se carga la entera. */
export function watchUnknownIcons(doc: Document = document, retryMs = 200): void {
  const known = new Set(ICON_NAMES.split(' '));
  const unknown = (icon: Element) => {
    // Solo su propio texto: el número de avisos (matBadge) va dentro del icono
    const name = [...icon.childNodes]
      .map((n) => (n.nodeType === Node.TEXT_NODE ? n.textContent : ''))
      .join('')
      .trim();
    return /^[a-z0-9_]+$/.test(name) && !known.has(name);
  };
  const full = () => loadIcons(doc, FULL_FONT, 'icons-full', retryMs);
  if ([...doc.querySelectorAll('mat-icon')].some(unknown)) {
    full();
    return;
  }
  const observer = new MutationObserver((changes) => {
    for (const { target, addedNodes } of changes) {
      const icons: Element[] = [];
      const holder = (target instanceof Element ? target : target.parentElement)?.closest(
        'mat-icon',
      );
      if (holder) icons.push(holder);
      addedNodes.forEach((n) => {
        if (n instanceof Element) icons.push(...n.querySelectorAll('mat-icon'));
      });
      if (icons.some(unknown)) {
        observer.disconnect();
        full();
        return;
      }
    }
  });
  observer.observe(doc, { childList: true, characterData: true, subtree: true });
}
