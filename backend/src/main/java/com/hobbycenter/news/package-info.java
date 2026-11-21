/**
 * News: fuentes RSS/Atom por hobby, importación programada con deduplicación, noticias
 * relacionadas con items del catálogo y su moderación (ver
 * Documentacion/03-dominios-ddd.md#news y ADR-048). Depende de Configuration (hobbies y su
 * módulo NEWS) y Content ({@link com.hobbycenter.content.ItemCatalog}).
 * API pública: {@link com.hobbycenter.news.NewsCatalog} (widget de noticias).
 */
@ApplicationModule(displayName = "News")
package com.hobbycenter.news;

import org.springframework.modulith.ApplicationModule;
