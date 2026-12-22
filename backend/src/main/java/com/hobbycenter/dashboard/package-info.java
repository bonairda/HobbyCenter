/**
 * Dashboard: dashboards personalizables del usuario (rejilla de widgets del catálogo de
 * Configuration), dashboard por defecto en el inicio, dashboards públicos y plantillas
 * (ver Documentacion/03-dominios-ddd.md#dashboard). Depende de Configuration (widgets,
 * temas, hobbies), Entitlements, Identity (privacidad), Collection (datos de widgets), Content (categorías de un hobby),
 * Social (widget de actividad), Community (widget de comunidades), News (widget de
 * noticias) y Engagement (widget de logros).
 */
@ApplicationModule(displayName = "Dashboard")
package com.hobbycenter.dashboard;

import org.springframework.modulith.ApplicationModule;
