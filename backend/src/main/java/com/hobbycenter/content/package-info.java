/**
 * Content: catálogo universal de items con atributos dinámicos validados contra el
 * schema de su tipo, taxonomías, imágenes, relaciones, búsqueda y moderación de
 * propuestas (ver Documentacion/03-dominios-ddd.md#content). Depende de
 * Configuration (schemas, taxonomías), Entitlements (propuestas) y Files (imágenes).
 * API pública: eventos de {@link com.hobbycenter.content.ContentEvents}, lectura con
 * {@link com.hobbycenter.content.ItemCatalog} e importación desde integraciones con
 * {@link com.hobbycenter.content.ItemImporter}.
 */
@ApplicationModule(displayName = "Content")
package com.hobbycenter.content;

import org.springframework.modulith.ApplicationModule;
