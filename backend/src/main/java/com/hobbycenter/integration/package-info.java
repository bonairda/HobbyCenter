/**
 * Integration: conectores con catálogos externos (IGDB en la Fase 7) que importan y
 * mantienen actualizados items del catálogo, con jobs de importación y referencias
 * externas (ver Documentacion/03-dominios-ddd.md#integration y ADR-043). Depende de
 * Content ({@link com.hobbycenter.content.ItemImporter}), Configuration (hobbies y
 * tipos), Files ({@link com.hobbycenter.files.ImageStore}) y Entitlements. API pública:
 * {@link com.hobbycenter.integration.SteamCatalog}, {@link com.hobbycenter.integration.MemberLists} y
 * {@link com.hobbycenter.integration.LivePrices}.
 */
@ApplicationModule(displayName = "Integration")
package com.hobbycenter.integration;

import org.springframework.modulith.ApplicationModule;
