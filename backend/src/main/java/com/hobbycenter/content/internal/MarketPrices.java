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
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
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

	/** Union Arena no está en Cardmarket. */
	private static final Map<String, String> GAMES = Map.ofEntries(Map.entry("MAGIC", "Magic"),
			Map.entry("POKEMON", "Pokemon"), Map.entry("YUGIOH", "YuGiOh"), Map.entry("ONE_PIECE", "OnePiece"),
			Map.entry("LORCANA", "Lorcana"), Map.entry("DIGIMON", "Digimon"),
			Map.entry("STAR_WARS_UNLIMITED", "StarWarsUnlimited"), Map.entry("DRAGON_BALL", "DragonBallSuper"),
			Map.entry("FLESH_AND_BLOOD", "FleshAndBlood"), Map.entry("GUNDAM", "Gundam"), Map.entry("RIFTBOUND", "Riftbound"));

	/**
	 * Juegos cuyo número va impreso entero en la carta (OP13-118) y en su ficha de Cardmarket: se busca por él.
	 * El título de nuestras fuentes lleva la variante («Red Super Alternate Art»), que Cardmarket no conoce.
	 */
	private static final Set<String> BY_NUMBER = Set.of("ONE_PIECE", "DIGIMON", "GUNDAM");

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
		ContentTypeSummary type = priced(contentTypeId);
		if (type == null) {
			return null;
		}
		SetGrouping g = type.setGrouping();
		String game = type.sectionAttribute() == null ? null : String.valueOf(attributes.get(type.sectionAttribute()));
		String url = url(title, attributes, game, g == null ? null : g.number());
		Long cents = cents(attributes, type.priceAttribute());
		if (cents == null && url == null) {
			return null;
		}
		boolean shown = cents != null && cents >= minCents();
		return new MarketPrice(shown ? cents : null, shown ? currency(attributes, type.priceAttribute()) : null, url,
				// Los precintados salen todos de TCGplayer (ADR-332)
				g != null && (game == null || FROM_CARDMARKET.contains(game)) ? "CARDMARKET" : "TCGPLAYER");
	}

	/** Céntimos de mercado; vacío si no los hay. */
	Optional<Long> cents(UUID contentTypeId, Map<String, Object> attributes) {
		return Optional.ofNullable(priced(contentTypeId)).map(t -> cents(attributes, t.priceAttribute()));
	}

	int minCents() {
		return settings.get(MIN_CENTS).map(v -> v instanceof Number n ? n.intValue() : DEFAULT_MIN_CENTS)
			.orElse(DEFAULT_MIN_CENTS);
	}

	private ContentTypeSummary priced(UUID contentTypeId) {
		return catalog.contentType(contentTypeId).filter(t -> t.priceAttribute() != null).orElse(null);
	}

	private static Long cents(Map<String, Object> attributes, String price) {
		return attributes.get(price) instanceof Map<?, ?> money && money.get("amount") instanceof Number n
				&& n.longValue() > 0 ? n.longValue() : null;
	}

	private static String currency(Map<String, Object> attributes, String price) {
		return attributes.get(price) instanceof Map<?, ?> money && money.get("currency") instanceof String c ? c
				: "EUR";
	}

	/** @param section el juego; @param number atributo con el número impreso, si es una carta */
	static String url(String title, Map<String, Object> attributes, String section, String number) {
		String game = section == null ? null : GAMES.get(section);
		if (game == null) {
			return null;
		}
		String lang = "es".equals(LocaleContextHolder.getLocale().getLanguage()) ? "es" : "en";
		String base = "https://www.cardmarket.com/" + lang + "/" + game + "/Products";
		return attributes.get(PRODUCT) instanceof String id && id.matches("\\d{1,12}") ? base + "?idProduct=" + id
				: base + "/Search?searchString=" + URLEncoder.encode(searched(title, attributes, section, number), StandardCharsets.UTF_8);
	}

	/** El número impreso, que encuentra la carta con todas sus variantes; un precintado, por lo que comparte su nombre (ADR-350). */
	private static String searched(String title, Map<String, Object> attributes, String game, String number) {
		if (number != null && BY_NUMBER.contains(game) && attributes.get(number) instanceof String value) {
			Matcher printed = PRINTED.matcher(value.strip().toUpperCase(Locale.ROOT));
			if (printed.matches()) {
				return printed.group(1);
			}
		}
		return number == null && attributes.get("kind") instanceof String kind ? SealedSearch.words(title, game, kind) : title;
	}

}
