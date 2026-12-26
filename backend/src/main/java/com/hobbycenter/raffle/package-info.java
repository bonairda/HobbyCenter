/**
 * Raffle: sorteos (ADR-323). La administración los prepara (texto, imagen, enlace, fechas, a quién van
 * dirigidos y cuántos premios), la gente se apunta gratis y al terminar se sacan los ganadores. Depende de
 * Identity ({@code UserDirectory}) y Files (imagen). También los organizan las
 * tiendas verificadas ({@code ShopTeams}) y las personas con la función {@code raffles.create} (ADR-326). API pública: {@link com.hobbycenter.raffle.RaffleWon}.
 */
@ApplicationModule(displayName = "Raffle")
package com.hobbycenter.raffle;

import org.springframework.modulith.ApplicationModule;
