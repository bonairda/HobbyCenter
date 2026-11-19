/**
 * Configuration: hobbies, módulos por hobby, tipos de contenido, schemas versionados
 * de atributos, categorías, tags, menús y ajustes del sistema (ver
 * Documentacion/03-dominios-ddd.md#configuration). No depende de ningún módulo.
 * API pública: {@link com.hobbycenter.configuration.HobbyCatalog},
 * {@link com.hobbycenter.configuration.MenuCatalog},
 * {@link com.hobbycenter.configuration.AttributeValidator},
 * {@link com.hobbycenter.configuration.SystemSettings}.
 */
@ApplicationModule(displayName = "Configuration")
package com.hobbycenter.configuration;

import org.springframework.modulith.ApplicationModule;
