package com.hobbycenter.content.internal;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Añadir items escaneando (Fase 17, ADR-059): candidatos del catálogo de un hobby a partir
 * de un código de barras (EAN/UPC/ISBN) o del texto reconocido en una foto (nombre de una
 * carta). El usuario siempre confirma; al confirmar un código, se recuerda para el item
 * ({@code item_codes}) y el siguiente que lo escanee lo encuentra directamente.
 */
@Service
@Transactional(readOnly = true)
class ItemScanService {

	/** Códigos aprendidos que un usuario puede asociar por hora. */
	static final int CODES_PER_HOUR = 60;

	/** Búsquedas por texto por usuario y minuto: la cámara lee sola, una tras otra (ADR-152) (cada una compara con todo el catálogo del hobby). */
	static final int TEXT_SCANS_PER_MINUTE = 300;

	/** Parecido (trigramas) a partir del que el nombre leído es el del item. */
	private static final double NAME_FOUND = 0.7;

	/** Parecido suficiente cuando además coincide el número. */
	private static final double SAME_NAME = 0.5;

	private static final int MAX_LINES = 12;

	private static final int MAX_RESULTS = 10;

	private final JdbcClient jdbc;

	private final ItemRepository items;

	private final ItemViews views;

	private final HobbyCatalog catalog;

	private final RateLimiter limiter;

	private final Clock clock;

	private final ItemConflicts conflicts;

	private final CardPictureMatcher pictures;

	ItemScanService(JdbcClient jdbc, ItemRepository items, ItemViews views, HobbyCatalog catalog, RateLimiter limiter,
			Clock clock, ItemConflicts conflicts, CardPictureMatcher pictures) {
		this.conflicts = conflicts;
		this.pictures = pictures;
		this.jdbc = jdbc;
		this.items = items;
		this.views = views;
		this.catalog = catalog;
		this.limiter = limiter;
		this.clock = clock;
	}

	// --- Código de barras ---------------------------------------------------------------

	/**
	 * Items publicados del hobby con ese código: los asociados por usuarios y los que lo
	 * tienen como valor de un atributo de texto (p.ej. {@code isbn}). Se prueban también las
	 * variantes equivalentes (UPC-A ↔ EAN-13, ISBN-10 ↔ ISBN-13).
	 */
	List<ItemCardView> byCode(String hobby, String section, String rawCode) {
		String code = normalize(rawCode);
		List<ContentTypeSummary> types = types(hobby);
		Set<String> variants = variants(code);
		Set<String> keys = new LinkedHashSet<>();
		for (ContentTypeSummary t : types) {
			catalog.publishedSchema(t.id())
				.ifPresent(s -> s.attributes()
					.stream()
					.filter(a -> a.type() == AttributeType.STRING)
					.forEach(a -> keys.add(a.key())));
		}
		List<String> conditions = new ArrayList<>();
		conditions.add("i.id IN (SELECT item_id FROM item_codes WHERE code IN (:codes))");
		Map<String, Object> params = new LinkedHashMap<>();
		int n = 0;
		for (String key : keys.stream().limit(40).toList()) {
			for (String v : variants) {
				// @> usa el índice GIN de attributes
				conditions.add("i.attributes @> jsonb_build_object(CAST(:k" + n + " AS text), CAST(:v" + n + " AS text))");
				params.put("k" + n, key);
				params.put("v" + n, v);
				n++;
			}
		}
		var spec = jdbc.sql("""
				SELECT i.id FROM items i
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)
				  AND (%s)%s
				ORDER BY lower(i.title), i.id
				LIMIT :limit
				""".formatted(String.join(" OR ", conditions), CardSets.IN_SECTION))
			.param("sectionAttr", CardSets.sectionAttribute(types, section))
			.param("section", section)
			.param("types", types.stream().map(ContentTypeSummary::id).toList())
			.param("codes", variants)
			.param("limit", MAX_RESULTS);
		for (Map.Entry<String, Object> p : params.entrySet()) {
			spec = spec.param(p.getKey(), p.getValue());
		}
		return cards(spec.query(UUID.class).list());
	}

	// --- Texto reconocido -----------------------------------------------------------------

	/**
	 * @param exact el item que es esa misma impresión; null si no está en el catálogo o no se sabe
	 * @param nameFound el primero se llama como lo leído, no solo se parece
	 * @param seen el dibujo de la foto es el de {@code exact} con seguridad (ADR-159)
	 * @param sameArt el dibujo es seguro, pero lo llevan varias y no se sabe cuál (ADR-214)
	 */
	record TextMatches(List<ItemCardView> items, UUID exact, CardReading reading, boolean nameFound, boolean seen,
			boolean sameArt) {
	}

	/** @param full el pie lleva su código entero («OP01-077»): es esa carta, en cualquiera de sus versiones */
	private record TextRow(UUID id, double name, boolean inSet, boolean inNumber, Integer year, boolean full) {

		/** Colección y número pesan más que el nombre: identifican la carta aunque esté en otro idioma. */
		double score(CardReading reading, boolean named) {
			// Si hay cartas con ese nombre, un número suelto de otra no la pone por delante
			boolean print = full || !named || name >= SAME_NAME;
			double score = name;
			if (print) {
				score += (inSet ? 0.5 : 0) + (inNumber ? 0.5 : 0) + (inSet && inNumber ? 0.5 : 0);
			}
			if (year != null && reading.year() != null) {
				// El copyright es del año de salida o del anterior (colecciones de enero)
				int diff = year - reading.year();
				score += diff == 0 ? 0.2 : diff == 1 ? 0.1 : 0;
			}
			return score;
		}

	}

	/**
	 * Candidatos para lo leído en una foto: por cada línea, títulos parecidos (trigramas) o contenidos
	 * en ella (en una carta de dos caras, la primera) y, con el pie de la carta (ADR-127), los de esa colección y número. El tipo dice qué
	 * atributos son ({@code set_grouping}).
	 */
	TextMatches byText(String hobby, String section, String text, String footer) {
		return byText(hobby, section, text, footer, null);
	}

	/**
	 * Lo mismo con la huella del dibujo de la foto (ADR-159): los parecidos entran como
	 * candidatos y suben; si el dibujo es seguro y solo hay una carta con él (o el pie dice
	 * cuál de sus reimpresiones), es esa aunque el texto no se haya leído.
	 */
	TextMatches byText(String hobby, String section, String text, String footer, CardPicture.Query picture) {
		List<ContentTypeSummary> types = types(hobby);
		List<String> lines = lines(text);
		CardReading reading = CardReading.of(footer, java.time.LocalDate.now(clock).getYear());
		HobbyCatalog.SetGrouping grouping = types.stream()
			.map(ContentTypeSummary::setGrouping)
			.filter(g -> g != null && g.number() != null)
			.findFirst()
			.orElse(null);
		boolean drawn = picture != null && grouping != null;
		if (lines.isEmpty() && (grouping == null || reading.numbers().isEmpty()) && !drawn) {
			return new TextMatches(List.of(), null, reading, false, false, false);
		}
		if (!limiter.tryAcquire("item-scan-text|" + CurrentUser.id(), TEXT_SCANS_PER_MINUTE, Duration.ofMinutes(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many scans, try again later");
		}
		String sectionAttr = CardSets.sectionAttribute(types, section);
		CardPictureMatcher.Result seen = !drawn ? CardPictureMatcher.Result.NONE
				: pictures.match(types.stream().filter(t -> t.setGrouping() != null).map(ContentTypeSummary::id).toList(),
						sectionAttr, section, picture);
		List<UUID> pictured = seen.candidates().stream().map(CardPictureMatcher.Candidate::id).toList();
		List<TextRow> rows = jdbc.sql("""
				WITH candidates AS (
				  SELECT i.id, similarity(hc_unaccent(lower(i.title)), l.line) AS score
				  FROM unnest(string_to_array(:lines, E'\\n')) AS l(line)
				  JOIN items i ON hc_unaccent(lower(i.title)) % l.line
				  UNION ALL
				  -- De dos títulos enteros en el renglón, el más largo («Pikachu ex» antes que «Pikachu»)
				  SELECT i.id, 1.0 + least(length(i.title), 80) * 0.002 FROM items i
				  WHERE hc_title_words(i.title) = ANY(string_to_array(:phrases, E'\\n')) AND i.deleted_at IS NULL
				  UNION ALL
				  SELECT i.id, 0.0 FROM items i
				  WHERE CAST(:numbers AS text) <> '' AND i.deleted_at IS NULL AND i.content_type_id IN (:types)
				    AND upper(split_part(ltrim(i.attributes ->> CAST(:numberAttr AS text), '0'), '_', 1)) = ANY(string_to_array(:numbers, ' '))
				    AND (upper(i.attributes ->> CAST(:setAttr AS text)) = ANY(string_to_array(:codes, ' '))
				         OR upper(split_part(ltrim(i.attributes ->> CAST(:numberAttr AS text), '0'), '_', 1)) = ANY(string_to_array(:fullNumbers, ' ')))
				  UNION ALL
				  -- Los de dibujo parecido (ADR-159)
				  SELECT i.id, 0.0 FROM items i WHERE i.id IN (:pictured)
				), scored AS (
				  SELECT id, max(score) AS name_score FROM candidates GROUP BY id
				)
				SELECT r.* FROM (
				  SELECT i.id, i.title, s.name_score, CAST(extract(year FROM i.release_date) AS int) AS year,
				         COALESCE(upper(i.attributes ->> CAST(:setAttr AS text)) = ANY(string_to_array(:codes, ' ')), false)
				           AS in_set,
				         COALESCE(upper(split_part(ltrim(i.attributes ->> CAST(:numberAttr AS text), '0'), '_', 1)) = ANY(string_to_array(:numbers, ' ')), false) AS in_number,
				         COALESCE(upper(split_part(ltrim(i.attributes ->> CAST(:numberAttr AS text), '0'), '_', 1)) = ANY(string_to_array(:fullNumbers, ' ')), false) AS full_code
				  FROM scored s JOIN items i ON i.id = s.id
				  WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)
				    AND (CAST(:sectionAttr AS text) IS NULL OR i.attributes ->> CAST(:sectionAttr AS text) = :section)
				) r
				ORDER BY r.name_score + CASE WHEN r.in_number THEN 1 ELSE 0 END + CASE WHEN r.in_set THEN 1 ELSE 0 END DESC,
				         lower(r.title), r.id
				LIMIT :limit
				""")
			.param("types", types.stream().map(ContentTypeSummary::id).toList())
			.param("sectionAttr", sectionAttr)
			.param("section", section)
			.param("pictured", pictured.isEmpty() ? List.of(NO_ITEM) : pictured)
			.param("setAttr", grouping == null ? null : grouping.key())
			.param("numberAttr", grouping == null ? null : grouping.number())
			.param("codes", String.join(" ", reading.tokens()))
			.param("numbers", String.join(" ", reading.numbers()))
			.param("fullNumbers", String.join(" ", reading.fullNumbers()))
			.param("lines", String.join("\n", lines))
			.param("phrases", String.join("\n", phrases(lines)))
			.param("limit", MAX_RESULTS * 10)
			.query((rs, n) -> new TextRow(rs.getObject("id", UUID.class), rs.getDouble("name_score"),
					rs.getBoolean("in_set") || rs.getBoolean("full_code"), rs.getBoolean("in_number"),
					rs.getObject("year", Integer.class), rs.getBoolean("full_code")))
			.list();
		boolean named = rows.stream().anyMatch(r -> r.name() >= NAME_FOUND);
		List<TextRow> best = rows.stream()
			.sorted(java.util.Comparator
				.comparingDouble((TextRow r) -> r.score(reading, named) + pictureBonus(seen, r.id()))
				.reversed())
			.limit(MAX_RESULTS)
			.toList();
		UUID exact = exact(best, reading, named);
		boolean sure = false;
		UUID first = null;
		// El código entero lo comparten todas las versiones de la carta: cuál es la dice el dibujo (ADR-230)
		Set<UUID> versions = new LinkedHashSet<>(rows.stream().filter(TextRow::full).map(TextRow::id).toList());
		if (versions.size() > 1) {
			List<CardPictureMatcher.Candidate> alike = seen.candidates()
				.stream()
				.filter(c -> versions.contains(c.id()) && c.score() >= DRAWN_AND_NAMED)
				.toList();
			UUID likely = alike.isEmpty() ? null : alike.getFirst().id();
			// Las reimpresiones llevan el mismo dibujo: se propone una, sin darla por segura
			boolean only = likely != null
					&& (alike.size() == 1 || alike.get(1).score() <= alike.getFirst().score() - CardPictureMatcher.MARGIN);
			return new TextMatches(cards(firstOf(likely, best)), only ? likely : null, reading,
					!best.isEmpty() && best.getFirst().name() >= NAME_FOUND, only, likely != null && !only);
		}
		if (seen.confident()) {
			// El pie dice cuál de las reimpresiones con ese dibujo; si no, solo vale si hay una
			if (exact == null && seen.sameArt().size() == 1) {
				exact = seen.sameArt().iterator().next();
			}
			sure = exact != null && seen.sameArt().contains(exact);
		}
		else if (exact == null) {
			exact = agreed(seen, rows);
			sure = exact != null;
			first = exact;
		}
		return new TextMatches(cards(firstOf(first, best)), exact, reading, !best.isEmpty() && best.getFirst().name() >= NAME_FOUND, sure,
				seen.confident() && !sure);
	}

	private static List<UUID> firstOf(UUID first, List<TextRow> best) {
		List<UUID> ids = new ArrayList<>(best.stream().map(TextRow::id).toList());
		if (first != null) {
			ids.remove(first);
			ids.addFirst(first);
		}
		return ids;
	}

	/** Parecido del dibujo que basta si además se ha leído el nombre de esa carta. */
	private static final double DRAWN_AND_NAMED = 0.72;

	/**
	 * Un brillo tapa parte del dibujo y no basta por sí solo; con el nombre leído, sí: de las cartas que se
	 * llaman así, la de dibujo más parecido, si ninguna otra se le acerca (ADR-214).
	 */
	private static UUID agreed(CardPictureMatcher.Result seen, List<TextRow> rows) {
		Set<UUID> named = new LinkedHashSet<>();
		rows.stream().filter(r -> r.name() >= NAME_FOUND).forEach(r -> named.add(r.id()));
		List<CardPictureMatcher.Candidate> both = seen.candidates().stream().filter(c -> named.contains(c.id())).toList();
		if (both.isEmpty() || both.getFirst().score() < DRAWN_AND_NAMED) {
			return null;
		}
		return both.size() > 1 && both.get(1).score() > both.getFirst().score() - CardPictureMatcher.MARGIN ? null
				: both.getFirst().id();
	}

	/** Id que no existe, para un {@code IN} sin candidatos. */
	private static final UUID NO_ITEM = new UUID(0, 0);

	/**
	 * Cuánto sube un candidato por su dibujo: mucho si es el reconocido con seguridad (pesa
	 * más que un nombre mal leído), algo si solo se parece.
	 */
	private static double pictureBonus(CardPictureMatcher.Result seen, UUID id) {
		if (seen.confident() && seen.sameArt().contains(id)) {
			return 3;
		}
		return Math.max(0, seen.scoreOf(id) - 0.6) * 4;
	}

	/**
	 * La misma impresión: colección y número o, si la colección no se lee (las cartas de Pokémon de antes
	 * de 2023 llevan un símbolo), nombre y número cuando solo hay una así, o una sola de ese año.
	 */
	private static UUID exact(List<TextRow> best, CardReading reading, boolean named) {
		List<TextRow> numbered = best.stream()
			.filter(TextRow::inNumber)
			.filter(r -> r.full() || r.name() >= SAME_NAME || (!named && r.inSet()))
			.toList();
		for (TextRow r : numbered) {
			if (r.inSet()) {
				return r.id();
			}
		}
		if (numbered.size() > 1) {
			numbered = numbered.stream().filter(r -> r.year() != null && r.year().equals(reading.year())).toList();
		}
		return numbered.size() == 1 ? numbered.getFirst().id() : null;
	}

	/**
	 * Trozos de palabras seguidas de cada línea, de 4 caracteres o más: si uno es un título entero, la
	 * carta es esa aunque el renglón lleve más cosas (el coste, los PS…).
	 */
	static Set<String> phrases(List<String> lines) {
		Set<String> out = new LinkedHashSet<>();
		for (String line : lines) {
			String[] words = line.split(" ");
			for (int from = 0; from < words.length; from++) {
				StringBuilder phrase = new StringBuilder();
				for (int to = from; to < words.length; to++) {
					phrase.append(to == from ? "" : " ").append(words[to]);
					if (phrase.length() >= 4) {
						out.add(phrase.toString());
					}
				}
			}
		}
		return out;
	}

	/** Líneas útiles del texto: en minúsculas, sin acentos ni signos, de 3 a 80 caracteres. */
	static List<String> lines(String text) {
		if (text == null) {
			return List.of();
		}
		Set<String> out = new LinkedHashSet<>();
		for (String raw : text.split("\\R")) {
			String line = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
				.replaceAll("\\p{M}+", "")
				.toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9]+", " ")
				.strip();
			if (line.length() > 80) {
				line = line.substring(0, 80).strip();
			}
			if (line.length() >= 3 && line.chars().filter(Character::isLetter).count() >= 3) {
				out.add(line);
			}
			if (out.size() == MAX_LINES) {
				break;
			}
		}
		return List.copyOf(out);
	}

	// --- Posibles duplicados -------------------------------------------------------------

	/**
	 * Items publicados del mismo tipo con un título parecido (trigramas, similitud ≥ 0,4) al del
	 * item dado, sin los de otro año ni, en cartas, otra edición (ADR-148); para que quien revisa una propuesta vea si ya existe (ADR-062).
	 */
	List<ItemCardView> similar(UUID itemId) {
		Item item = items.findLive(itemId).orElseThrow(() -> ApiException.notFound("Item"));
		List<UUID> ids = jdbc.sql("""
				SELECT i.id FROM items i JOIN items me ON me.id = :id
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id = :type AND i.id <> :id
				  AND NOT hc_item_conflict(i.release_date, i.attributes, me.release_date, me.attributes,
				                           CAST(:groupings AS jsonb) -> i.content_type_id::text)
				  AND similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:title))) >= 0.4
				ORDER BY similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:title))) DESC, i.id
				LIMIT 5
				""")
			.param("type", item.getContentTypeId())
			.param("id", itemId)
			.param("title", item.getTitle())
			.param("groupings", conflicts.groupings(List.of(item.getContentTypeId())))
			.query(UUID.class)
			.list();
		return cards(ids);
	}

	// --- Códigos aprendidos -----------------------------------------------------------------

	/** Recuerda que el código escaneado corresponde a este item (lo confirma el usuario). */
	@Transactional
	void addCode(UUID itemId, String rawCode) {
		String code = normalize(rawCode);
		Item item = items.findLive(itemId).filter(Item::isPublished).orElseThrow(() -> ApiException.notFound("Item"));
		boolean publicType = catalog.contentType(item.getContentTypeId()).map(ContentTypeSummary::isPublic).orElse(false);
		if (!publicType) {
			throw ApiException.notFound("Item");
		}
		UUID user = CurrentUser.id();
		if (!limiter.tryAcquire("item-code|" + user, CODES_PER_HOUR, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many codes, try again later");
		}
		jdbc.sql("""
				INSERT INTO item_codes (code, item_id, added_by, created_at) VALUES (:code, :item, :user, :now)
				ON CONFLICT (code, item_id) DO NOTHING
				""")
			.param("code", code)
			.param("item", itemId)
			.param("user", user)
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.update();
	}

	List<String> codes(UUID itemId) {
		return jdbc.sql("SELECT code FROM item_codes WHERE item_id = :item ORDER BY created_at, code")
			.param("item", itemId)
			.query(String.class)
			.list();
	}

	@Transactional
	void removeCode(UUID itemId, String code) {
		int removed = jdbc.sql("DELETE FROM item_codes WHERE item_id = :item AND code = :code")
			.param("item", itemId)
			.param("code", code == null ? "" : code.strip().toUpperCase(Locale.ROOT))
			.update();
		if (removed == 0) {
			throw ApiException.notFound("Code");
		}
	}

	// --- Utilidades ---------------------------------------------------------------------------

	/** Dígitos de un EAN-8, UPC-A, EAN-13 o ITF-14, o un ISBN-10 (puede acabar en X). */
	static String normalize(String raw) {
		String code = raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
		if (!code.matches("\\d{8,14}") && !code.matches("\\d{9}[\\dX]")) {
			throw ApiException.badRequest("invalid-code", "code: 8-14 digits (EAN, UPC, ISBN)");
		}
		return code;
	}

	/** El código y sus equivalentes: UPC-A ↔ EAN-13 con 0 delante, ISBN-10 ↔ ISBN-13 (978). */
	static Set<String> variants(String code) {
		Set<String> out = new LinkedHashSet<>();
		out.add(code);
		if (code.length() == 12) {
			out.add("0" + code);
		}
		if (code.length() == 13 && code.startsWith("0")) {
			out.add(code.substring(1));
		}
		if (code.length() == 10) {
			String isbn13 = "978" + code.substring(0, 9);
			out.add(isbn13 + ean13Check(isbn13));
		}
		if (code.length() == 13 && code.startsWith("978")) {
			String body = code.substring(3, 12);
			out.add(body + isbn10Check(body));
		}
		return out;
	}

	private static int ean13Check(String twelve) {
		int sum = 0;
		for (int i = 0; i < 12; i++) {
			sum += (twelve.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
		}
		return (10 - sum % 10) % 10;
	}

	private static String isbn10Check(String nine) {
		int sum = 0;
		for (int i = 0; i < 9; i++) {
			sum += (nine.charAt(i) - '0') * (10 - i);
		}
		int check = (11 - sum % 11) % 11;
		return check == 10 ? "X" : String.valueOf(check);
	}

	private List<ContentTypeSummary> types(String hobby) {
		if (hobby == null || hobby.isBlank()) {
			throw ApiException.badRequest("validation", "hobby: required");
		}
		catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby"));
		List<ContentTypeSummary> types = catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbySlug().equals(hobby))
			.toList();
		if (types.isEmpty()) {
			throw ApiException.notFound("Hobby");
		}
		return types;
	}

	private List<ItemCardView> cards(List<UUID> ids) {
		return ids.isEmpty() ? List.of() : views.inOrder(ids, items.findLive(ids), views::card);
	}

}
