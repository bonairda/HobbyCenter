/**
 * Community: comunidades (de un hobby o libres, públicas o privadas), miembros con roles
 * y estados, foros, topics y posts, con su moderación (ver
 * Documentacion/03-dominios-ddd.md#community y ADR-047). Depende de Identity
 * (usuarios, bloqueos), Configuration (hobbies y su módulo COMMUNITY), Entitlements y Files
 * (avatar).
 * API pública: {@link com.hobbycenter.community.CommunityCatalog} y los eventos de
 * {@link com.hobbycenter.community.CommunityEvents}.
 */
@ApplicationModule(displayName = "Community")
package com.hobbycenter.community;

import org.springframework.modulith.ApplicationModule;
