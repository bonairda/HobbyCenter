/**
 * Social: actividad de los usuarios (generada desde eventos de Collection e Identity),
 * feed de seguidos y amigos, comentarios, reacciones y menciones (ver
 * Documentacion/03-dominios-ddd.md#social y ADR-044). El grafo social (seguir,
 * amistad, bloqueo) vive en Identity. Depende de Identity, Collection (eventos),
 * Content y Configuration. API pública: eventos de {@link com.hobbycenter.social.SocialEvents}.
 */
@ApplicationModule(displayName = "Social")
package com.hobbycenter.social;

import org.springframework.modulith.ApplicationModule;
