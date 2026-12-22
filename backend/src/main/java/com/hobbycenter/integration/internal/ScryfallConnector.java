package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector Scryfall (cartas de Magic: The Gathering; sin credenciales, unas 10
 * peticiones por segundo). Cada carta es una impresión concreta (id de Scryfall). Scryfall
 * no publica fechas de cambio, así que la sincronización incremental no refresca nada:
 * los datos de una impresión no cambian (los precios no se importan).
 */
@Component
class ScryfallConnector implements CatalogConnector {

	static final String CODE = "SCRYFALL";

	/** Máximo de identificadores de {@code /cards/collection}. */
	private static final int BATCH = 75;

	private final ConnectorHttp http;

	ScryfallConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("Scryfall", props.scryfall(), props.userAgent(), json, clock);
	}

	@Override
	public String section() {
		return "MAGIC";
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public boolean livePrices() {
		return true;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of();
	}

	@Override
	public void test(Map<String, String> credentials) {
		if (http.get("/sets?page=1", Map.of()) == null) {
			throw new ConnectorException("Scryfall did not answer", false);
		}
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q);
		if (clean.isEmpty()) {
			return List.of();
		}
		JsonNode result = http.get("/cards/search?unique=prints&order=released&q=" + encode(clean), Map.of());
		List<ExternalHit> hits = new ArrayList<>();
		if (result == null) {
			return hits;
		}
		for (JsonNode c : result.path("data")) {
			if (hits.size() >= Math.clamp(limit, 1, 50)) {
				break;
			}
			LocalDate date = date(c);
			hits.add(new ExternalHit(text(c.path("id")), text(c.path("name")), date == null ? null : date.getYear(),
					image(c, "normal"), List.of(text(c.path("set_name")) + " #" + text(c.path("collector_number"))),
					text(c.path("set_name")), text(c.path("collector_number"))));
		}
		return hits;
	}

	/** Set y número bastan (valen para la carta en cualquier idioma); sin set, número y nombre. */
	@Override
	public List<ExternalHit> searchPrint(Map<String, String> credentials, PrintRef print, int limit) {
		String name = cleanQuery(print.name());
		if (print.number() == null || (print.setCode() == null && name.isEmpty())) {
			return List.of();
		}
		return search(credentials, Map.of(), print.setCode() != null
				? "set:" + print.setCode().toLowerCase(Locale.ROOT) + " cn:" + print.number()
				: "cn:" + print.number() + " " + name, limit);
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<String> ids = externalIds.stream()
			.filter(id -> id != null && id.matches("[0-9a-f-]{36}"))
			.distinct()
			.toList();
		List<ExternalRecord> records = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += BATCH) {
			List<Map<String, String>> identifiers = ids.subList(i, Math.min(ids.size(), i + BATCH))
				.stream()
				.map(id -> Map.of("id", id))
				.toList();
			JsonNode result = http.post("/cards/collection", Map.of("identifiers", identifiers), Map.of());
			if (result != null) {
				result.path("data").forEach(c -> records.add(toRecord(c)));
			}
		}
		return records;
	}

	/** Cartas más jugadas (orden EDHREC), solo en papel; después, todas las demás impresiones. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		java.util.Set<String> ids = new java.util.LinkedHashSet<>();
		collect("/cards/search?unique=cards&order=edhrec&q=" + encode("game:paper"), ids, limit);
		collect("/cards/search?unique=prints&order=released&q=" + encode("game:paper"), ids, limit);
		return List.copyOf(ids);
	}

	private void collect(String first, java.util.Set<String> ids, int limit) {
		String next = first;
		while (next != null && ids.size() < limit) {
			JsonNode page = http.get(next, Map.of());
			if (page == null) {
				break;
			}
			for (JsonNode c : page.path("data")) {
				if (ids.size() < limit) {
					ids.add(text(c.path("id")));
				}
			}
			String url = text(page.path("next_page"));
			next = page.path("has_more").asBoolean(false) && url.startsWith(http.api()) ? url.substring(http.api().length())
					: null;
		}
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		return List.of();
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	private ExternalRecord toRecord(JsonNode c) {
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("game", section());
		attributes.put("set", cut(blankToNull(text(c.path("set_name"))), 200));
		attributes.put("setCode", blankToNull(text(c.path("set")).toUpperCase(Locale.ROOT)));
		attributes.put("collectorNumber", cut(blankToNull(text(c.path("collector_number"))), 20));
		attributes.put("rarity", blankToNull(text(c.path("rarity")).toUpperCase(Locale.ROOT)));
		// Precio en Cardmarket que da Scryfall (ADR-162)
		attributes.put("marketPrice", CardTraits.euros(text(c.path("prices").path("eur"))));
		attributes.put("cardmarketId", CardTraits.product(text(c.path("cardmarket_id"))));
		List<String> colors = new ArrayList<>();
		JsonNode colorNode = c.has("colors") ? c.path("colors") : c.path("card_faces").path(0).path("colors");
		colorNode.forEach(x -> colors.add(text(x)));
		if (colors.isEmpty()) {
			colors.add("C");
		}
		attributes.put("colors", colors);
		// Para los filtros (ADR-231)
		attributes.put("cost", CardTraits.whole(text(c.path("cmc"))));
		JsonNode front = c.has("power") || c.has("toughness") ? c : c.path("card_faces").path(0);
		attributes.put("power", CardTraits.stat(text(front.path("power"))));
		attributes.put("defense", CardTraits.stat(text(front.path("toughness"))));
		attributes.put("subtypes", CardTraits.magicSubtypes(text(c.path("type_line"))));
		List<String> keywords = new ArrayList<>();
		c.path("keywords").forEach(k -> keywords.add(text(k)));
		attributes.put("keywords", CardTraits.values(keywords, 60, 30));
		attributes.put("treatment", treatment(c));
		attributes.put("manaCost", cut(blankToNull(face(c, "mana_cost")), 100));
		attributes.put("cardType", cut(blankToNull(text(c.path("type_line"))), 200));
		attributes.put("artist", cut(blankToNull(text(c.path("artist"))), 200));
		attributes.put("year", CardTraits.year(date(c)));
		attributes.put("category", CardTraits.magicCategories(text(c.path("type_line"))));
		String oracle = face(c, "oracle_text");
		return new ExternalRecord(text(c.path("id")), blankToNull(text(c.path("scryfall_uri"))), null, null, null,
				text(c.path("name")), blankToNull(oracle), date(c), attributes, image(c, "large"), List.of());
	}

	/** Versión de la impresión: sin borde, showcase, arte completo… */
	private static List<String> treatment(JsonNode c) {
		java.util.Set<String> out = new java.util.LinkedHashSet<>();
		if ("borderless".equals(text(c.path("border_color")))) {
			out.add("BORDERLESS");
		}
		if (c.path("full_art").asBoolean(false)) {
			out.add("FULL_ART");
		}
		c.path("frame_effects").forEach(e -> {
			switch (text(e)) {
				case "showcase" -> out.add("SHOWCASE");
				case "extendedart" -> out.add("EXTENDED_ART");
				default -> {
				}
			}
		});
		LocalDate released = date(c);
		// El marco de 1993 y 1997 en una carta de ahora
		if (released != null && released.getYear() >= 2010 && text(c.path("frame")).matches("199[37]")) {
			out.add("RETRO");
		}
		if (c.path("promo").asBoolean(false)) {
			out.add("EVENT");
		}
		return List.copyOf(out);
	}

	/** Campo de la carta o, en cartas de dos caras, de las caras unidas. */
	private static String face(JsonNode c, String field) {
		if (c.hasNonNull(field)) {
			return text(c.path(field));
		}
		List<String> parts = new ArrayList<>();
		c.path("card_faces").forEach(f -> {
			String v = text(f.path(field));
			if (!v.isBlank()) {
				parts.add(v);
			}
		});
		return String.join(field.equals("mana_cost") ? " // " : "\n—\n", parts);
	}

	private static String image(JsonNode c, String size) {
		JsonNode uris = c.has("image_uris") ? c.path("image_uris") : c.path("card_faces").path(0).path("image_uris");
		return blankToNull(text(uris.path(size)));
	}

	private static LocalDate date(JsonNode c) {
		try {
			String d = text(c.path("released_at"));
			return d.isBlank() ? null : LocalDate.parse(d);
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

}
