/** Con algo de esto en la pantalla se está haciendo algo que se perdería al recargar. */
const BUSY_ANYWHERE =
  'dialog[open], [role=dialog], [role=menu], .cdk-overlay-backdrop, video, .save-bar, hc-dashboard-editor';
/** Dentro de la página: el buscador de la barra no cuenta. */
const FIELDS =
  'input:is(:not([type]), [type=text], [type=number], [type=email], [type=password], [type=url], [type=tel], [type=date]), textarea';

/** ¿Se puede recargar sin que nadie pierda lo que tiene a medias? (ADR-317) */
export function nothingInHand(doc: Document = document): boolean {
  if (doc.querySelector(BUSY_ANYWHERE)) return false;
  const main = doc.querySelector('main');
  if (!main) return true;
  if (main.querySelector('.ng-dirty')) return false;
  const typed = [...main.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>(FIELDS)].some(
    (f) => f.value.trim() !== '' && f.value !== f.defaultValue,
  );
  return (
    !typed &&
    ![...main.querySelectorAll('[contenteditable=true]')].some((e) => e.textContent?.trim())
  );
}
