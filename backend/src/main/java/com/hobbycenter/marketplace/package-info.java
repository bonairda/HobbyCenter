/**
 * Marketplace v1: anuncios creados desde la colección (venta, intercambio o ambos), ofertas
 * y contraofertas, transacciones que registran el acuerdo entre usuarios (sin pagos en la
 * plataforma, ADR-011), mensajes entre las partes y valoraciones (ver
 * Documentacion/03-dominios-ddd.md#marketplace y ADR-053). Depende de Identity (usuarios,
 * bloqueos), Configuration (hobbies y módulo MARKETPLACE), Content (items), Collection
 * (lo que tiene cada usuario y traspasos al completar), Entitlements ({@code marketplace.sell},
 * {@code marketplace.max_active_listings}) y Files (fotos).
 * API pública: {@link com.hobbycenter.marketplace.MarketplaceCatalog} y los eventos de
 * {@link com.hobbycenter.marketplace.MarketplaceEvents}.
 */
@ApplicationModule(displayName = "Marketplace")
package com.hobbycenter.marketplace;

import org.springframework.modulith.ApplicationModule;
