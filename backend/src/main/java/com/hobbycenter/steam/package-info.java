/**
 * Steam: la cuenta de Steam que cada persona vincula, con sus juegos, horas y logros (ADR-133). Solo
 * los ve ella. Depende de Integration ({@code SteamCatalog}: qué item es cada juego), Content,
 * Configuration, Collection (añadir a la colección) e Identity (datos personales). No expone API a
 * otros módulos.
 */
@ApplicationModule(displayName = "Steam")
package com.hobbycenter.steam;

import org.springframework.modulith.ApplicationModule;
