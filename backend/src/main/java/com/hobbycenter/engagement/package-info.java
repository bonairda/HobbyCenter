/**
 * Engagement: reseñas de items con nota media, estadísticas personales (proyecciones de
 * lectura sobre Collection) y logros configurables por reglas sobre métricas del usuario
 * (ver Documentacion/03-dominios-ddd.md#engagement y ADR-049). Depende de Identity
 * (usuarios, privacidad, bloqueos), Configuration (hobbies y módulos REVIEWS, STATISTICS y
 * ACHIEVEMENTS), Content (items), Collection (eventos y estadísticas), Community (posts),
 * Files (avatares) y Entitlements (estadísticas avanzadas, Fase 14).
 * API pública: {@link com.hobbycenter.engagement.EngagementCatalog} y los eventos de
 * {@link com.hobbycenter.engagement.EngagementEvents}.
 */
@ApplicationModule(displayName = "Engagement")
package com.hobbycenter.engagement;

import org.springframework.modulith.ApplicationModule;
