package com.hobbycenter.integration.internal;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hobbycenter.shared.pricing.ExchangeRates;

import com.hobbycenter.integration.internal.TcgCsvConnector.Game;

import tools.jackson.databind.json.JsonMapper;

/**
 * Los juegos de cartas que salen de TCGCSV (ADR-246). Otro juego es otro método de aquí con el número de
 * su categoría de TCGplayer, su opción en el atributo «game» y su integración (migración).
 */
@Configuration
class TcgCsvGames {

	private final IntegrationProperties props;

	private final JsonMapper json;

	private final Clock clock;

	private final ExchangeRates rates;

	TcgCsvGames(IntegrationProperties props, JsonMapper json, Clock clock, ExchangeRates rates) {
		this.props = props;
		this.json = json;
		this.clock = clock;
		this.rates = rates;
	}

	private TcgCsvConnector of(String game, int category) {
		return new TcgCsvConnector(new Game("TCGCSV_" + game, game, category), props, json, clock, rates);
	}

	@Bean
	CatalogConnector lorcanaCards() {
		return of("LORCANA", 71);
	}

	@Bean
	CatalogConnector digimonCards() {
		return of("DIGIMON", 63);
	}

	@Bean
	CatalogConnector starWarsUnlimitedCards() {
		return of("STAR_WARS_UNLIMITED", 79);
	}

	@Bean
	CatalogConnector riftboundCards() {
		return of("RIFTBOUND", 89);
	}

	@Bean
	CatalogConnector dragonBallCards() {
		return of("DRAGON_BALL", 80);
	}

	@Bean
	CatalogConnector fleshAndBloodCards() {
		return of("FLESH_AND_BLOOD", 62);
	}

	@Bean
	CatalogConnector gundamCards() {
		return of("GUNDAM", 86);
	}

	@Bean
	CatalogConnector unionArenaCards() {
		return of("UNION_ARENA", 81);
	}

}
