package com.hobbycenter.content.internal;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.SetGrouping;
import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.content.ItemCatalog.MarketPrice;

/**
 * Precio de mercado de una carta y su ficha en Cardmarket (ADR-187). Por debajo de
 * {@value #MIN_CENTS} no se da precio, solo el enlace: un céntimo arriba o abajo no dice nada.
 */
@Component
class MarketPrices {

	/** Desde cuántos céntimos se enseña el precio; 0 = siempre. */
	static final String MIN_CENTS = "catalog.market-price-min-cents";

	static final int DEFAULT_MIN_CENTS = 100;

	/** Ficha del producto en Cardmarket, si la fuente de la carta la da. */
	private static final String PRODUCT = "cardmarketId";

	private static final Map<String, String> GAMES = Map.of("MAGIC", "Magic", "POKEMON", "Pokemon", "YUGIOH", "YuGiOh",
			"ONE_PIECE", "OnePiece", "LORCANA", "Lorcana", "DIGIMON", "Digimon", "STAR_WARS_UNLIMITED", "StarWarsUnlimited",
			"DRAGON_BALL", "DragonBallSuper", "FLESH_AND_BLOOD", "FleshAndBlood");

	/**
	 * Juegos cuyo número va impreso entero en la carta (OP13-118) y en su ficha de Cardmarket: se busca por él.
	 * El título de nuestras fuentes lleva la variante («Red Super Alternate Art»), que Cardmarket no conoce.
	 */
	private static final Set<String> BY_NUMBER = Set.of("ONE_PIECE", "DIGIMON");

	/** Lo que sigue a «_» distingue las variantes en la fuente; no está en la carta. */
	private static final Pattern PRINTED = Pattern.compile("([A-Z]{1,4}\\d{0,3}-\\d{2,4})(_.*)?");

	/** Las fuentes de estos dan el precio de Cardmarket; las de los demás, el de TCGplayer (ADR-230, ADR-246). */
	private static final Set<String> FROM_CARDMARKET = Set.of("MAGIC", "POKEMON", "YUGIOH");

	private final HobbyCatalog catalog;

	private final SystemSettings settings;

	MarketPrices(HobbyCatalog catalog, SystemSettings settings) {
		this.catalog = catalog;
		this.settings = settings;
	}

	/** Null si el tipo de contenido no tiene precio de mercado. */
	MarketPrice of(UUID contentTypeId, String title, Map<String, Object> attributes) {
		SetGrouping g = grouping(contentTypeId);
		if (g == null) {
			return null;
		}
		String url = url(title, attributes, g);
		Long cents = cents(attributes, g);
		if (cents == null && url == null) {
			return null;
		}
		boolean shown = cents != null && cents >= minCents();
		return new MarketPrice(shown ? cents : null, shown ? currency(attributes, g) : null, url,
				g.group() == null || FROM_CARDMARKET.contains(String.valueOf(attributes.get(g.group()))) ? "CARDMARKET" : "TCGPLAYER");
	}

	/** Céntimos de mercado; vacío si no los hay. */
	Optional<Long> cents(UUID contentTypeId, Map<String, Object> attributes) {
		return Optional.ofNullable(grouping(contentTypeId)).map(g -> cents(attributes, g));
	}

	int minCents() {
		return settings.get(MIN_CENTS).map(v -> v instanceof Number n ? n.intValue() : DEFAULT_MIN_CENTS)
			.orElse(DEFAULT_MIN_CENTS);
	}

	private SetGrouping grouping(UUID contentTypeId) {
		return catalog.contentType(contentTypeId)
			.map(HobbyCatalog.ContentTypeSummary::setGrouping)
			.filter(g -> g.price() != null)
			.orElse(null);
	}

	private static Long cents(Map<String, Object> attributes, SetGrouping g) {
		return attributes.get(g.price()) instanceof Map<?, ?> money && money.get("amount") instanceof Number n
				&& n.longValue() > 0 ? n.longValue() : null;
	}

	private static String currency(Map<String, Object> attributes, SetGrouping g) {
		return attributes.get(g.price()) instanceof Map<?, ?> money && money.get("currency") instanceof String c ? c
				: "EUR";
	}

	static String url(String title, Map<String, Object> attributes, SetGrouping g) {
		String game = g.group() == null ? null : GAMES.get(String.valueOf(attributes.get(g.group())));
		if (game == null) {
			return null;
		}
		String lang = "es".equals(LocaleContextHolder.getLocale().getLanguage()) ? "es" : "en";
		String base = "https://www.cardmarket.com/" + lang + "/" + game + "/Products";
		return attributes.get(PRODUCT) instanceof String id && id.matches("\\d{1,12}") ? base + "?idProduct=" + id
				: base + "/Search?searchString=" + URLEncoder.encode(searched(title, attributes, g), StandardCharsets.UTF_8);
	}

	/** El número impreso, que encuentra la carta con todas sus variantes; sin él, el título. */
	private static String searched(String title, Map<String, Object> attributes, SetGrouping g) {
		if (g.number() != null && BY_NUMBER.contains(String.valueOf(attributes.get(g.group())))
				&& attributes.get(g.number()) instanceof String number) {
			Matcher printed = PRINTED.matcher(number.strip().toUpperCase(Locale.ROOT));
			if (printed.matches()) {
				return printed.group(1);
			}
		}
		return title;
	}

}
