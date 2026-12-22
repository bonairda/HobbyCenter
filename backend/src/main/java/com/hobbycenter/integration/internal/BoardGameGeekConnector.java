package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.plain;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.io.StringReader;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Juegos de mesa (ADR-247) con la API XML de BoardGameGeek, que pide registrar la aplicación y mandar
 * su clave. No da una lista de los más conocidos: el orden sale de Wikidata (datos CC0), por en
 * cuántas Wikipedias está cada juego que tiene número de BoardGameGeek.
 */
@Component
class BoardGameGeekConnector implements CatalogConnector {

	static final String CODE = "BOARDGAMEGEEK";

	private static final String TOKEN = "token";

	/** Lo que admite cada petición. */
	private static final int BATCH = 20;

	private static final int MAX_PLAYERS = 8;

	private static final int MIN_RATINGS = 30;

	private static final String KNOWN = "SELECT ?b (MAX(?s) AS ?n) WHERE { ?g wdt:P2339 ?b ; wikibase:sitelinks ?s . }"
			+ " GROUP BY ?b ORDER BY DESC(?n) ?b";

	private final ConnectorHttp http;

	private final ConnectorHttp wikidata;

	BoardGameGeekConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("BoardGameGeek", props.boardgamegeek(), props.userAgent(), json, clock);
		this.wikidata = new ConnectorHttp("Wikidata", props.wikidata(), props.userAgent(), json, clock);
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of(TOKEN);
	}

	@Override
	public void test(Map<String, String> credentials) {
		things(credentials, List.of("13"));
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q);
		if (clean.isEmpty()) {
			return List.of();
		}
		// La búsqueda no trae imágenes ni orden: se piden las fichas de los primeros y salen los más votados
		Element found = xml("/search?type=boardgame,boardgameexpansion&query=" + encode(clean), credentials);
		List<String> ids = new ArrayList<>(new LinkedHashSet<>(items(found).stream().map(i -> i.getAttribute("id")).toList()));
		return things(credentials, ids.subList(0, Math.min(ids.size(), BATCH))).stream()
			.sorted(java.util.Comparator.comparingInt(BoardGameGeekConnector::votes).reversed())
			.limit(Math.clamp(limit, 1, 50))
			.map(t -> new ExternalHit(t.getAttribute("id"), title(t), number(t, "yearpublished"), child(t, "thumbnail"),
					links(t, "boardgamedesigner").stream().limit(2).toList()))
			.toList();
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<String> ids = externalIds.stream().filter(i -> i != null && i.matches("[1-9]\\d{0,8}")).distinct().toList();
		List<ExternalRecord> out = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += BATCH) {
			things(credentials, ids.subList(i, Math.min(ids.size(), i + BATCH))).forEach(t -> out.add(toRecord(t, mapping)));
		}
		return out;
	}

	/** Lo que se juega ahora y, después, los más conocidos. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		Set<String> ids = new LinkedHashSet<>(hot(credentials));
		JsonNode known = wikidata.get("/sparql?format=json&query=" + encode(KNOWN), Map.of());
		if (known != null) {
			known.path("results").path("bindings").forEach(b -> {
				String id = text(b.path("b").path("value"));
				if (id.matches("[1-9]\\d{0,8}")) {
					ids.add(id);
				}
			});
		}
		return ids.stream().limit(limit).toList();
	}

	/** No dice cuándo cambia un juego: se añade lo que se juega ahora y aún no estaba. */
	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		Set<String> known = new HashSet<>(externalIds);
		return known.isEmpty() ? List.of() : hot(credentials).stream().filter(id -> !known.contains(id)).toList();
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	private List<String> hot(Map<String, String> credentials) {
		return items(xml("/hot?type=boardgame", credentials)).stream().map(i -> i.getAttribute("id")).toList();
	}

	private List<Element> things(Map<String, String> credentials, List<String> ids) {
		return ids.isEmpty() ? List.of() : items(xml("/thing?stats=1&id=" + String.join(",", ids), credentials));
	}

	// --- Ficha ----------------------------------------------------------------------------------

	static ExternalRecord toRecord(Element t, Map<String, Object> mapping) {
		Map<String, Object> attributes = new LinkedHashMap<>();
		Integer min = number(t, "minplayers");
		Integer max = number(t, "maxplayers");
		attributes.put("players", players(min, max));
		attributes.put("bestPlayers", best(t));
		attributes.put("playtime", positive(number(t, "playingtime")));
		attributes.put("minAge", positive(number(t, "minage")));
		Element ratings = path(t, "statistics", "ratings");
		attributes.put("weight", ratings == null ? null : weight(decimal(ratings, "averageweight")));
		attributes.put("categories", ConnectorHttp.mapValues(links(t, "boardgamecategory"), mapping, "categories"));
		attributes.put("mechanics", ConnectorHttp.mapValues(links(t, "boardgamemechanic"), mapping, "mechanics"));
		attributes.put("designers", CardTraits.values(named(links(t, "boardgamedesigner")), 150, 10));
		attributes.put("artists", CardTraits.values(named(links(t, "boardgameartist")), 150, 10));
		attributes.put("publishers", CardTraits.values(named(links(t, "boardgamepublisher")), 150, 5));
		Integer year = number(t, "yearpublished");
		attributes.put("year", year == null || year <= 0 ? null : year.toString());
		attributes.put("rating", ratings == null || votes(t) < MIN_RATINGS ? null
				: (int) Math.round(decimal(ratings, "average") * 10));
		String id = t.getAttribute("id");
		boolean expansion = t.getAttribute("type").equals("boardgameexpansion");
		String base = !expansion ? null : links(t, "boardgameexpansion", true).stream().findFirst().orElse(null);
		return new ExternalRecord(id, "https://boardgamegeek.com/boardgame/" + id, null, expansion ? "EXPANSION" : null, base,
				cut(title(t), 300), plain(child(t, "description")), null, attributes, child(t, "image"), List.of());
	}

	/** Con cuántas personas se puede jugar, una a una; «8» es ocho o más. */
	static List<String> players(Integer min, Integer max) {
		if (min == null || min < 1) {
			return List.of();
		}
		List<String> out = new ArrayList<>();
		for (int n = Math.min(min, MAX_PLAYERS); n <= Math.min(max == null || max < min ? min : max, MAX_PLAYERS); n++) {
			out.add(String.valueOf(n));
		}
		return out;
	}

	/** Con cuántas dice la mayoría que es mejor. */
	private static List<String> best(Element t) {
		String winner = null;
		int most = 0;
		for (Element poll : children(t, "poll")) {
			if (poll.getAttribute("name").equals("suggested_numplayers")) {
				for (Element option : children(poll, "results")) {
					for (Element r : children(option, "result")) {
						int votes = integer(r.getAttribute("numvotes"));
						if (r.getAttribute("value").equals("Best") && votes > most) {
							most = votes;
							winner = option.getAttribute("numplayers");
						}
					}
				}
			}
		}
		return winner == null || !winner.matches("\\d{1,3}") ? List.of()
				: List.of(String.valueOf(Math.min(Integer.parseInt(winner), MAX_PLAYERS)));
	}

	/** De 1 a 5, como lo parte la propia BoardGameGeek. */
	static String weight(double w) {
		return w <= 0 ? null : w < 1.8 ? "LIGHT" : w < 2.6 ? "MEDIUM_LIGHT" : w < 3.4 ? "MEDIUM" : w < 4.2 ? "MEDIUM_HEAVY" : "HEAVY";
	}

	private static int votes(Element t) {
		Element ratings = path(t, "statistics", "ratings");
		return ratings == null ? 0 : (int) decimal(ratings, "usersrated");
	}

	private static String title(Element t) {
		return children(t, "name").stream()
			.filter(n -> n.getAttribute("type").equals("primary"))
			.map(n -> n.getAttribute("value"))
			.findFirst()
			.orElse("");
	}

	private static List<String> named(List<String> names) {
		return names.stream().filter(n -> !n.startsWith("(")).toList();
	}

	private static List<String> links(Element t, String type) {
		return children(t, "link").stream()
			.filter(l -> l.getAttribute("type").equals(type))
			.map(l -> l.getAttribute("value"))
			.toList();
	}

	private static List<String> links(Element t, String type, boolean inbound) {
		return children(t, "link").stream()
			.filter(l -> l.getAttribute("type").equals(type) && l.getAttribute("inbound").equals("true") == inbound)
			.map(l -> l.getAttribute("id"))
			.toList();
	}

	// --- XML ------------------------------------------------------------------------------------

	private Element xml(String path, Map<String, String> credentials) {
		String token = credentials.get(TOKEN);
		String body = http.getText(path, token == null || token.isBlank() ? Map.of() : Map.of("Authorization", "Bearer " + token.strip()));
		return body == null ? null : parse(body);
	}

	/** Sin DTD ni entidades externas. */
	static Element parse(String body) {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			factory.setXIncludeAware(false);
			factory.setExpandEntityReferences(false);
			var builder = factory.newDocumentBuilder();
			builder.setErrorHandler(null);
			return builder.parse(new InputSource(new StringReader(body))).getDocumentElement();
		}
		catch (Exception ex) {
			throw new ConnectorException("BoardGameGeek answered something that is not XML", ex);
		}
	}

	static List<Element> items(Element root) {
		return root == null ? List.of() : children(root, "item");
	}

	private static List<Element> children(Element parent, String name) {
		List<Element> out = new ArrayList<>();
		for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element e && e.getTagName().equals(name)) {
				out.add(e);
			}
		}
		return out;
	}

	private static Element path(Element from, String... names) {
		Element at = from;
		for (String name : names) {
			at = at == null ? null : children(at, name).stream().findFirst().orElse(null);
		}
		return at;
	}

	private static String child(Element t, String name) {
		Element e = path(t, name);
		return e == null || e.getTextContent().isBlank() ? null : e.getTextContent().strip();
	}

	private static Integer number(Element t, String name) {
		Element e = path(t, name);
		String v = e == null ? "" : e.getAttribute("value");
		return v.matches("-?\\d{1,6}") ? Integer.valueOf(v) : null;
	}

	private static Integer positive(Integer n) {
		return n == null || n <= 0 ? null : n;
	}

	private static double decimal(Element t, String name) {
		Element e = path(t, name);
		String v = e == null ? "" : e.getAttribute("value");
		return v.matches("\\d{1,9}(\\.\\d+)?") ? Double.parseDouble(v) : 0;
	}

	private static int integer(String v) {
		return v.matches("\\d{1,9}") ? Integer.parseInt(v) : 0;
	}

}
