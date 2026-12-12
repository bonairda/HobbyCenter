/**
 * «/» o Ctrl/Cmd+K llevan al buscador desde cualquier página, salvo escribiendo en un campo.
 * Va aparte del buscador para que el shell lo use sin cargarlo (el buscador es diferido, ADR-109).
 */
export function isSearchShortcut(e: KeyboardEvent): boolean {
  const target = e.target as HTMLElement | null;
  const typing =
    !!target && (target.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(target.tagName));
  const isSlash = e.key === '/' && !typing && !e.ctrlKey && !e.metaKey && !e.altKey;
  const isCtrlK = e.key.toLowerCase() === 'k' && (e.ctrlKey || e.metaKey);
  return isSlash || isCtrlK;
}
