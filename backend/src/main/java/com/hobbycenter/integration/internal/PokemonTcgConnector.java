package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector Pokémon TCG API (v2; sin clave, unas 30 peticiones por minuto). Cada carta es
 * una impresión ({@code gym2-2}). La rareza se traduce con {@code rarities} del mapping y,
 * si no está, cualquier «Rare…» cuenta como {@code RARE}. Los cambios se detectan por la
 * fecha de actualización de la edición.
 */
@Component
class PokemonTcgConnector implements CatalogConnector {

	static final String CODE = "POKEMONTCG";

	private static final int BATCH = 50;

	/** Máximo de la API por página. */
	private static final int PAGE = 250;

	private static final String SELECT = "id,name,supertype,subtypes,types,set,number,artist,rarity,flavorText,images,rules";

	private static final DateTimeFormatter SLASH_DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");

	private static final DateTimeFormatter SLASH_TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");

	private final ConnectorHttp http;

	PokemonTcgConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("Pokémon TCG", props.pokemontcg(), props.userAgent(), json, clock);
	}

	@Override
	public String section() {
		return "POKEMON";
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of();
	}

	@Override
	public void test(Map<String, String> credentials) {
		http.get("/sets?pageSize=1", Map.of());
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q).replaceAll("[:()*]", " ").strip();
		if (clean.isEmpty()) {
			return List.of();
		}
		return hits("name:\"" + clean + "*\"", limit);
	}

	/** Número y código de la colección; si no da nada, el número y cuántas cartas tiene («025/198»). */
	@Override
	public List<ExternalHit> searchPrint(Map<String, String> credentials, PrintRef print, int limit) {
		if (print.number() == null) {
			return List.of();
		}
		List<ExternalHit> found = print.setCode() == null ? List.of()
				: hits("number:" + print.number() + " set.ptcgoCode:" + print.setCode(), limit);
		return found.isEmpty() && print.total() != null
				? hits("number:" + print.number() + " set.printedTotal:" + print.total(), limit) : found;
	}

	private List<ExternalHit> hits(String query, int limit) {
		JsonNode result = http.get("/cards?orderBy=-set.releaseDate&pageSize=" + Math.clamp(limit, 1, 50) + "&select=" + SELECT
				+ "&q=" + encode(query), Map.of());
		List<ExternalHit> hits = new ArrayList<>();
		if (result != null) {
			for (JsonNode c : result.path("data")) {
				LocalDate date = date(text(c.path("set").path("releaseDate")));
				hits.add(new ExternalHit(text(c.path("id")), text(c.path("name")), date == null ? null : date.getYear(),
						blankToNull(text(c.path("images").path("small"))),
						List.of(text(c.path("set").path("name")) + " #" + text(c.path("number")))));
			}
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<String> ids = ids(externalIds);
		List<ExternalRecord> records = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += BATCH) {
			for (JsonNode c : byIds(ids.subList(i, Math.min(ids.size(), i + BATCH)))) {
				records.add(toRecord(c, mapping));
			}
		}
		return records;
	}

	/** Pokémon, de las ediciones más recientes a las más antiguas; después, entrenadores y energías. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		java.util.Set<String> ids = new java.util.LinkedHashSet<>();
		for (String kind : List.of("supertype:pokemon", "-supertype:pokemon")) {
			for (int page = 1; ids.size() < limit; page++) {
				JsonNode result = http.get("/cards?select=id&orderBy=-set.releaseDate&pageSize=" + PAGE + "&page=" + page + "&q="
						+ encode(kind), Map.of());
				if (result == null) {
					break;
				}
				for (JsonNode c : result.path("data")) {
					if (ids.size() < limit) {
						ids.add(text(c.path("id")));
					}
				}
				if (result.path("data").size() < PAGE) {
					break;
				}
			}
		}
		return List.copyOf(ids);
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		List<String> ids = ids(externalIds);
		List<String> changed = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += BATCH) {
			for (JsonNode c : byIds(ids.subList(i, Math.min(ids.size(), i + BATCH)))) {
				Instant updated = instant(text(c.path("set").path("updatedAt")));
				if (updated != null && updated.isAfter(since)) {
					changed.add(text(c.path("id")));
				}
			}
		}
		return changed;
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	private List<JsonNode> byIds(List<String> ids) {
		String q = ids.stream().map(id -> "id:" + id).collect(Collectors.joining(" OR "));
		JsonNode result = http.get("/cards?pageSize=" + BATCH + "&select=" + SELECT + "&q=" + encode(q), Map.of());
		List<JsonNode> cards = new ArrayList<>();
		if (result != null) {
			result.path("data").forEach(cards::add);
		}
		return cards;
	}

	private ExternalRecord toRecord(JsonNode c, Map<String, Object> mapping) {
		JsonNode set = c.path("set");
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("game", section());
		attributes.put("set", cut(blankToNull(text(set.path("name"))), 200));
		String code = blankToNull(text(set.path("ptcgoCode")));
		attributes.put("setCode", cut((code == null ? text(set.path("id")) : code).toUpperCase(Locale.ROOT), 10));
		attributes.put("collectorNumber", cut(blankToNull(text(c.path("number"))), 20));
		attributes.put("rarity", rarity(text(c.path("rarity")), mapping));
		List<String> type = new ArrayList<>();
		type.add(text(c.path("supertype")));
		c.path("subtypes").forEach(s -> type.add(text(s)));
		String cardType = String.join(" — ", type.stream().filter(s -> !s.isBlank()).toList());
		List<String> energies = new ArrayList<>();
		c.path("types").forEach(t -> energies.add(text(t)));
		if (!energies.isEmpty()) {
			cardType += " · " + String.join(", ", energies);
		}
		attributes.put("cardType", cut(blankToNull(cardType), 200));
		attributes.put("artist", cut(blankToNull(text(c.path("artist"))), 200));
		List<String> text = new ArrayList<>();
		c.path("rules").forEach(r -> text.add(text(r)));
		String flavor = blankToNull(text(c.path("flavorText")));
		if (flavor != null) {
			text.add(flavor);
		}
		return new ExternalRecord(text(c.path("id")), "https://pokemontcg.io/card/" + text(c.path("id")),
				instant(text(set.path("updatedAt"))), null, null, text(c.path("name")),
				blankToNull(String.join("\n\n", text)), date(text(set.path("releaseDate"))), attributes,
				blankToNull(text(c.path("images").path("large"))), List.of());
	}

	@SuppressWarnings("unchecked")
	private static String rarity(String raw, Map<String, Object> mapping) {
		if (raw.isBlank()) {
			return null;
		}
		Map<String, Object> table = mapping.get("rarities") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
		if (table.get(raw) instanceof String v) {
			return v;
		}
		return raw.contains("Rare") ? "RARE" : raw.contains("Promo") ? "SPECIAL" : null;
	}

	private static List<String> ids(Collection<String> externalIds) {
		return externalIds.stream().filter(id -> id != null && id.matches("[A-Za-z0-9.]{1,20}-[A-Za-z0-9]{1,20}")).distinct().toList();
	}

	private static LocalDate date(String s) {
		try {
			return s.isBlank() ? null : LocalDate.parse(s, SLASH_DATE);
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

	private static Instant instant(String s) {
		try {
			return s.isBlank() ? null : LocalDateTime.parse(s, SLASH_TIME).toInstant(ZoneOffset.UTC);
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

}
