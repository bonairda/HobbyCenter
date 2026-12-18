package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

/** Clasificación PEGI y web oficial desde IGDB, con su modelo antiguo y el nuevo. */
class IgdbMappingTests {

	private final JsonMapper json = JsonMapper.builder().build();

	@Test
	void pegiFromOldAndNewModels() {
		// Antiguo: category 2 = PEGI, rating 4 = 16 (la ESRB, category 1, se ignora)
		assertThat(IgdbConnector.pegi(json.readTree("[{\"category\":1,\"rating\":11},{\"category\":2,\"rating\":4}]")))
			.isEqualTo("PEGI_16");
		// Nuevo: organization 2 = PEGI con la categoría expandida
		assertThat(IgdbConnector.pegi(json.readTree("[{\"organization\":2,\"rating_category\":{\"rating\":\"PEGI 7\"}}]")))
			.isEqualTo("PEGI_7");
		assertThat(IgdbConnector.pegi(json.readTree("[{\"organization\":2,\"rating_category\":{\"rating\":\"Eighteen\"}}]")))
			.isEqualTo("PEGI_18");
		assertThat(IgdbConnector.pegi(json.readTree("[{\"organization\":1,\"rating_category\":{\"rating\":\"M\"}}]"))).isNull();
		assertThat(IgdbConnector.pegi(json.readTree("[]"))).isNull();
	}

	@Test
	void officialWebsite() {
		assertThat(IgdbConnector.officialWebsite(json.readTree(
				"[{\"category\":13,\"url\":\"https://store.steampowered.com/app/1\"},{\"category\":1,\"url\":\"https://thewitcher.com\"}]")))
			.isEqualTo("https://thewitcher.com");
		assertThat(IgdbConnector.officialWebsite(json.readTree("[{\"type\":1,\"url\":\"https://portal2.com\"}]")))
			.isEqualTo("https://portal2.com");
		assertThat(IgdbConnector.officialWebsite(json.readTree("[{\"type\":1,\"url\":\"javascript:alert(1)\"}]"))).isNull();
	}

	/** ADR-165: un juego trae sus DLC y expansiones, para importarlos y enlazarlos con él. */
	@Test
	void dlcsAndExpansionsComeWithTheirGame() {
		assertThat(IgdbConnector.contents(json.readTree("{\"dlcs\":[3001,3002],\"expansions\":[4001]}")))
			.containsExactly("3001", "3002", "4001");
		assertThat(IgdbConnector.contents(json.readTree("{\"id\":72}"))).isEmpty();
	}

}
