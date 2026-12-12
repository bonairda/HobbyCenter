import { Injectable } from '@angular/core';
import { DefaultTranspiler, TranspileParams } from '@jsverse/transloco';

/**
 * Plurales en los textos (ADR-109), con una sintaxis como la de ICU limitada a lo que usamos:
 * `{count, plural, one {# vez} other {# veces}}` (también `=0 {…}`). `#` es el número.
 *
 * Solo se toca el texto que contiene «, plural,»; el resto pasa intacto al transpilador de
 * Transloco (las variables con `{{ }}` siguen igual). La regla de plural es la del idioma del
 * documento (`<html lang>`), que pone LanguageService.
 */
export function applyPlurals(
  text: string,
  params: Record<string, unknown> | undefined,
  lang: string,
): string {
  if (!text.includes(', plural,')) return text;
  let out = '';
  let i = 0;
  while (i < text.length) {
    const start = text.indexOf('{', i);
    if (start < 0) {
      out += text.slice(i);
      break;
    }
    const head = /^\{\s*(\w+)\s*,\s*plural\s*,/.exec(text.slice(start));
    // `{{ x }}` (variables de Transloco) y llaves que no son un plural se dejan como están
    if (!head || text[start + 1] === '{') {
      out += text.slice(i, start + 1);
      i = start + 1;
      continue;
    }
    const end = matching(text, start);
    if (end < 0) {
      out += text.slice(i);
      break;
    }
    out += text.slice(i, start);
    out += choose(text.slice(start + head[0].length, end), Number(params?.[head[1]] ?? 0), lang);
    i = end + 1;
  }
  return out;
}

/** Índice de la llave que cierra la que abre en {@code open}. */
function matching(text: string, open: number): number {
  let depth = 0;
  for (let j = open; j < text.length; j++) {
    if (text[j] === '{') depth++;
    else if (text[j] === '}' && --depth === 0) return j;
  }
  return -1;
}

/** Elige la forma (`=n`, la categoría del idioma u `other`) y pone el número en `#`. */
function choose(body: string, n: number, lang: string): string {
  const forms = new Map<string, string>();
  let j = 0;
  while (j < body.length) {
    const sel = /^\s*(=\d+|zero|one|two|few|many|other)\s*\{/.exec(body.slice(j));
    if (!sel) break;
    const open = j + sel[0].length - 1;
    const close = matching(body, open);
    if (close < 0) break;
    forms.set(sel[1], body.slice(open + 1, close));
    j = close + 1;
  }
  const category = new Intl.PluralRules(lang).select(n);
  const form = forms.get('=' + n) ?? forms.get(category) ?? forms.get('other') ?? '';
  return form.replace(/#/g, new Intl.NumberFormat(lang).format(n));
}

@Injectable()
export class PluralTranspiler extends DefaultTranspiler {
  override transpile(params: TranspileParams): unknown {
    if (typeof params.value === 'string' && params.value.includes(', plural,')) {
      const lang = (typeof document !== 'undefined' && document.documentElement.lang) || 'es';
      return super.transpile({ ...params, value: applyPlurals(params.value, params.params, lang) });
    }
    return super.transpile(params);
  }
}
