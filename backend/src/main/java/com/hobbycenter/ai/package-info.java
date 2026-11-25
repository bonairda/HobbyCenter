/**
 * AI: ayudas de inteligencia artificial para usuarios Premium (Fase 18, ADR-061). El
 * proveedor (Claude por defecto, con Claude Haiku 5.5, o cualquiera compatible con la API de
 * OpenAI), el modelo, la clave, los precios y el presupuesto mensual se configuran en
 * administración, sin cambiar código. API pública: {@link com.hobbycenter.ai.AiAssistant}.
 * Depende de Entitlements (permiso {@code ai.assist} y límite diario).
 */
@ApplicationModule(displayName = "AI")
package com.hobbycenter.ai;

import org.springframework.modulith.ApplicationModule;
