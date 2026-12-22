package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector YGOPRODeck (Yu-Gi-Oh!; sin clave, 20 peticiones por segundo). Cada item es una
 * carta (no una impresión concreta: edición y rareza dependen de la impresión y no se
 * importan). YGOPRODeck pide no enlazar sus imágenes, así que se copian como todas.
 * Populares = cartas «staple»; sin sincronización incremental (no publica fechas de
 * cambio).
 */
@Component
class YgoProDeckConnector implements CatalogConnector {

	static final String CODE = "YGOPRODECK";

	private static final int BATCH = 50;

	/** Cartas por página al recorrer el catálogo. */
	private static final int PAGE = 500;

	private final ConnectorHttp http;

	YgoProDeckConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("YGOPRODeck", props.ygoprodeck(), props.userAgent(), json, clock);
	}

	@Override
	public String section() {
		return "YUGIOH";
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
		http.get("/checkDBVer.php", Map.of());
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q);
		if (clean.isEmpty()) {
			return List.of();
		}
		return hits(http.getOrEmpty("/cardinfo.php?offset=0&num=" + Math.clamp(limit, 1, 50) + "&fname=" + encode(clean),
				Map.of()));
	}

	private static List<ExternalHit> hits(JsonNode result) {
		List<ExternalHit> hits = new ArrayList<>();
		if (result != null) {
			for (JsonNode c : result.path("data")) {
				hits.add(new ExternalHit(text(c.path("id")), text(c.path("name")), null, image(c, "image_url_small"),
						List.of(text(c.path("type")))));
			}
		}
		return hits;
	}

	/** El código de 8 cifras de la esquina inferior es el id de la carta, en cualquier idioma. */
	@Override
	public List<ExternalHit> searchPrint(Map<String, String> credentials, PrintRef print, int limit) {
		if (print.passcode() == null || !print.passcode().matches("[0-9]{8}")) {
			return List.of();
		}
		return hits(http.getOrEmpty("/cardinfo.php?id=" + Long.parseLong(print.passcode()), Map.of()));
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<String> ids = externalIds.stream().filter(id -> id != null && id.matches("\\d{1,10}")).distinct().toList();
		List<ExternalRecord> records = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += BATCH) {
			// misc=yes trae la fecha en que salió en el juego de cartas
			JsonNode result = http.getOrEmpty("/cardinfo.php?misc=yes&id="
					+ String.join(",", ids.subList(i, Math.min(ids.size(), i + BATCH))), Map.of());
			if (result != null) {
				result.path("data").forEach(c -> records.add(toRecord(c)));
			}
		}
		return records;
	}

	/** Las «staple» (unas 60) y después todo el catálogo, por páginas. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		java.util.Set<String> ids = new java.util.LinkedHashSet<>();
		collect("/cardinfo.php?staple=yes", ids, limit);
		for (int offset = 0; ids.size() < limit; offset += PAGE) {
			if (collect("/cardinfo.php?num=" + PAGE + "&offset=" + offset, ids, limit) < PAGE) {
				break;
			}
		}
		return List.copyOf(ids);
	}

	/** @return cartas que traía la respuesta */
	private int collect(String path, java.util.Set<String> ids, int limit) {
		JsonNode result = http.getOrEmpty(path, Map.of());
		if (result == null) {
			return 0;
		}
		for (JsonNode c : result.path("data")) {
			if (ids.size() < limit) {
				ids.add(text(c.path("id")));
			}
		}
		return result.path("data").size();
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
		String type = text(c.path("type"));
		String race = text(c.path("race"));
		List<String> stats = new ArrayList<>();
		if (c.path("level").isInt()) {
			stats.add("★" + c.path("level").asInt());
		}
		if (!text(c.path("attribute")).isBlank()) {
			stats.add(text(c.path("attribute")));
		}
		if (c.path("atk").isInt()) {
			stats.add("ATK " + c.path("atk").asInt() + (c.path("def").isInt() ? " / DEF " + c.path("def").asInt() : ""));
		}
		String cardType = race.isBlank() ? type : type + " — " + race;
		if (!stats.isEmpty()) {
			cardType += " · " + String.join(" · ", stats);
		}
		attributes.put("cardType", cut(blankToNull(cardType), 200));
		LocalDate released = released(c);
		attributes.put("year", CardTraits.year(released));
		attributes.put("category", CardTraits.yugiohCategory(type));
		attributes.put("ygoAttribute", CardTraits.yugiohAttribute(text(c.path("attribute"))));
		// Para los filtros (ADR-231)
		boolean monster = type.contains("Monster") || type.equals("Token");
		attributes.put("ygoFrame", CardTraits.yugiohFrames(type, text(c.path("frameType"))));
		attributes.put("subtypes", CardTraits.values(List.of(race), 60, 1));
		JsonNode level = c.path("level").isInt() ? c.path("level") : c.path("linkval");
		attributes.put("level", monster && level.isInt() ? String.valueOf(level.asInt()) : null);
		attributes.put("archetype", cut(blankToNull(text(c.path("archetype"))), 100));
		attributes.put("power", monster ? CardTraits.stat(text(c.path("atk"))) : null);
		attributes.put("defense", monster ? CardTraits.stat(text(c.path("def"))) : null);
		List<String> sets = new ArrayList<>();
		c.path("card_sets").forEach(s -> sets.add(text(s.path("set_name"))));
		attributes.put("printedIn", CardTraits.values(sets, 200, 150));
		// Precio en Cardmarket (ADR-162)
		attributes.put("marketPrice", CardTraits.euros(text(c.path("card_prices").path(0).path("cardmarket_price"))));
		return new ExternalRecord(text(c.path("id")), blankToNull(text(c.path("ygoprodeck_url"))), null, null, null,
				text(c.path("name")), blankToNull(text(c.path("desc"))), released, attributes, image(c, "image_url"),
				List.of());
	}

	/** La primera salida en el juego de cartas (TCG) o, si no, en el japonés (OCG). */
	private static LocalDate released(JsonNode c) {
		JsonNode misc = c.path("misc_info").path(0);
		for (String field : List.of("tcg_date", "ocg_date")) {
			try {
				String d = text(misc.path(field));
				if (!d.isBlank()) {
					return LocalDate.parse(d);
				}
			}
			catch (java.time.format.DateTimeParseException ex) {
				// fecha rara: se prueba la siguiente
			}
		}
		return null;
	}

	private static String image(JsonNode c, String field) {
		return blankToNull(text(c.path("card_images").path(0).path(field)));
	}

}
