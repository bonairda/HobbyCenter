import { Pipe, PipeTransform } from '@angular/core';

/** La imagen pequeña (320 px) de una miniatura nuestra; las de otras webs se quedan como están. */
export function smallImage<T extends string | null | undefined>(url: T): T {
  return (url?.replace(/(\/api\/v1\/files\/[^?]+)\?size=thumb$/, '$1?size=small') ?? url) as T;
}

/**
 * Para lo que se pinta a menos de unos 110 px de ancho: filas de una lista, avatares, logotipos
 * (ADR-285). Las tarjetas de una rejilla siguen con la miniatura.
 */
@Pipe({ name: 'smallImage' })
export class SmallImage implements PipeTransform {
  transform<T extends string | null | undefined>(url: T): T {
    return smallImage(url);
  }
}
