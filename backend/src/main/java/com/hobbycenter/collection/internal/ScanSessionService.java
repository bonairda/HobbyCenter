package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.CardsScanned;
import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.content.ItemCatalog.MarketPrice;
import com.hobbycenter.shared.pricing.ExchangeRates;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Historial de escaneos (ADR-357): cada tanda de cartas leídas seguidas y, si son sobres, cuál salió en cada
 * uno y lo que valía. Es un recuerdo: borrarlo no quita nada de la colección. Cada cambio se avisa, para
 * verlo a la vez en otra pantalla (ADR-358).
 */
@Service
@Transactional
class ScanSessionService {

	private static final int PAGE = 20;

	/** Cartas que se apuntan en una tanda: las siguientes entran en la colección, pero no aquí. */
	static final int MAX_CARDS = 1000;

	private final JdbcClient jdbc;

	private final ItemCatalog catalog;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final ExchangeRates rates;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	ScanSessionService(JdbcClient jdbc, ItemCatalog catalog, ItemRefs refs, HobbyRules rules, ExchangeRates rates,
			ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.refs = refs;
		this.rules = rules;
		this.rates = rates;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * En qué tanda entra una carta; se crea con la primera.
	 * @param pack de qué sobre ha salido; null si son cartas sueltas
	 */
	record ScanSessionRef(@NotNull UUID id, String section, @Positive @Max(1000) Integer pack) {
	}

	/** @param costCents lo que costaron los sobres, en euros; null = sin apuntar */
	record ScanSessionEdit(@Size(max = 120) String name, @PositiveOrZero @Max(100_000_000) Long costCents) {
	}

	/**
	 * @param valueCents lo que valían al salir, en euros
	 * @param best la que más valía
	 */
	record ScanSessionView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) boolean opening,
			String name, Long costCents, @Schema(requiredMode = REQUIRED) Instant startedAt,
			@Schema(requiredMode = REQUIRED) Instant lastAt, @Schema(requiredMode = REQUIRED) int cards,
			@Schema(requiredMode = REQUIRED) int packs, @Schema(requiredMode = REQUIRED) long valueCents,
			CollectionItemRef best) {
	}

	record ScanSessionPage(@Schema(requiredMode = REQUIRED) List<ScanSessionView> content,
			@Schema(requiredMode = REQUIRED) boolean hasMore) {
	}

	/**
	 * @param item null si aún no se ha dicho cuál es @param nowCents lo que vale hoy, en euros
	 * @param pending sigue por revisar @param sure es esa misma impresión, no la más probable de varias iguales
	 */
	record ScanSessionCardView(@Schema(requiredMode = REQUIRED) UUID id, CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) int pack, String language, Long valueCents, Long nowCents,
			@Schema(requiredMode = REQUIRED) boolean pending, @Schema(requiredMode = REQUIRED) boolean sure,
			@Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	/** @param cards de la primera a la última */
	record ScanSessionDetail(@Schema(requiredMode = REQUIRED) ScanSessionView session,
			@Schema(requiredMode = REQUIRED) List<ScanSessionCardView> cards) {
	}

	private record Row(UUID id, UUID hobbyId, String section, boolean opening, String name, Long costCents, Instant startedAt,
			Instant lastAt, int cards, int packs, long valueCents, UUID best) {
	}

	private record CardRow(UUID id, UUID itemId, int pack, String language, Long valueCents, Instant createdAt, boolean pending,
			boolean sure) {
	}

	// --- Al escanear ----------------------------------------------------------------------

	/** @param item la carta; null si falta elegirla @param hobbyId el de la carta o el de sus alternativas */
	void add(UUID userId, ScanSessionRef ref, UUID scanId, UUID hobbyId, UUID item, String language) {
		HobbySummary hobby = rules.activeHobby(hobbyId).orElse(null);
		if (hobby == null) {
			return;
		}
		Timestamp now = Timestamp.from(clock.instant());
		// El id de otra persona o de otro hobby no se toca: la carta entra igual en la colección
		int mine = jdbc.sql("""
				INSERT INTO scan_sessions (id, user_id, hobby_id, section, opening, started_at, last_at)
				VALUES (:id, :u, :hobby, :section, :opening, :now, :now)
				ON CONFLICT (id) DO UPDATE SET last_at = excluded.last_at
				WHERE scan_sessions.user_id = excluded.user_id AND scan_sessions.hobby_id = excluded.hobby_id
				""")
			.param("id", ref.id())
			.param("u", userId)
			.param("hobby", hobbyId)
			.param("section", section(hobbyId, ref.section()), java.sql.Types.VARCHAR)
			.param("opening", ref.pack() != null)
			.param("now", now)
			.update();
		if (mine == 0) {
			return;
		}
		int added = jdbc.sql("""
				INSERT INTO scan_session_cards (id, session_id, item_id, pack, language, value_cents, created_at)
				SELECT :id, :session, :item, :pack, :language, :value, :now
				WHERE (SELECT count(*) FROM scan_session_cards WHERE session_id = :session) < :max
				ON CONFLICT (id) DO NOTHING
				""")
			.param("id", scanId)
			.param("session", ref.id())
			.param("item", item, java.sql.Types.OTHER)
			.param("pack", ref.pack() == null ? 1 : ref.pack())
			.param("language", language, java.sql.Types.CHAR)
			.param("value", value(item), java.sql.Types.BIGINT)
			.param("now", now)
			.param("max", MAX_CARDS)
			.update();
		if (added > 0) {
			tell(userId, ref.id(), true, null);
		}
	}

	/** Era otra carta u otro idioma. @param chosen la persona ha dicho cuál es */
	void change(UUID userId, UUID scanId, UUID item, String language, boolean chosen) {
		jdbc.sql("""
				UPDATE scan_session_cards c
				SET value_cents = CASE WHEN c.item_id IS DISTINCT FROM :item THEN :value ELSE c.value_cents END,
				    item_id = :item, language = :language
				FROM scan_sessions s WHERE s.id = c.session_id AND s.user_id = :u AND c.id = :id RETURNING c.session_id
				""")
			.param("id", scanId)
			.param("u", userId)
			.param("item", item, java.sql.Types.OTHER)
			.param("value", value(item), java.sql.Types.BIGINT)
			.param("language", language, java.sql.Types.CHAR)
			.query(UUID.class)
			.list()
			.forEach(session -> tell(userId, session, false, chosen ? scanId : null));
	}

	void reviewed(UUID userId, List<UUID> scanIds) {
		if (!scanIds.isEmpty()) {
			jdbc.sql("""
					SELECT DISTINCT s.id FROM scan_sessions s JOIN scan_session_cards c ON c.session_id = s.id
					WHERE s.user_id = :u AND c.id IN (:ids)
					""").param("u", userId).param("ids", scanIds).query(UUID.class).list()
				.forEach(session -> tell(userId, session, false, null));
		}
	}

	/** Deshecha: no salió. Si era la única, la tanda tampoco queda. */
	void remove(UUID userId, UUID scanId) {
		jdbc.sql("""
				DELETE FROM scan_session_cards c USING scan_sessions s
				WHERE s.id = c.session_id AND s.user_id = :u AND c.id = :id RETURNING c.session_id
				""").param("id", scanId).param("u", userId).query(UUID.class).list().forEach(session -> {
			tell(userId, session, false, null);
			jdbc.sql("""
					DELETE FROM scan_sessions s WHERE s.id = :id AND s.name IS NULL AND s.cost_cents IS NULL
					AND NOT EXISTS (SELECT 1 FROM scan_session_cards c WHERE c.session_id = s.id)
					""").param("id", session).update();
		});
	}

	private void tell(UUID userId, UUID session, boolean added, UUID chosen) {
		jdbc.sql("SELECT hobby_id, section FROM scan_sessions WHERE id = :id")
			.param("id", session)
			.query((rs, n) -> new CardsScanned(userId, session,
					rules.activeHobby(rs.getObject(1, UUID.class)).map(HobbySummary::slug).orElse(null), rs.getString(2), added,
					chosen))
			.optional()
			.filter(e -> e.hobby() != null)
			.ifPresent(events::publishEvent);
	}

	private String section(UUID hobbyId, String section) {
		try {
			return catalog.requireSection(hobbyId, section);
		}
		catch (ApiException ex) {
			return null;
		}
	}

	private Long value(UUID item) {
		return item == null ? null : catalog.find(item).map(catalog::market).map(this::euros).orElse(null);
	}

	private Long euros(MarketPrice p) {
		if (p == null || p.amountCents() == null) {
			return null;
		}
		return "EUR".equals(p.currency()) ? p.amountCents() : rates.convert(p.amountCents(), p.currency(), "EUR");
	}

	// --- El historial ---------------------------------------------------------------------

	private static final String SELECT = """
			SELECT s.*, count(c.id) AS cards, count(DISTINCT c.pack) AS packs, coalesce(sum(c.value_cents), 0) AS total,
			       (array_agg(c.item_id ORDER BY c.value_cents DESC NULLS LAST, c.created_at) FILTER (WHERE c.item_id IS NOT NULL))[1] AS best
			FROM scan_sessions s LEFT JOIN scan_session_cards c ON c.session_id = s.id
			""";

	/** Las de un hobby, la última la primera. */
	@Transactional(readOnly = true)
	ScanSessionPage list(UUID userId, String hobby, String section, int page) {
		UUID hobbyId = rules.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		String only = section == null || section.isBlank() ? "" : section;
		List<Row> rows = jdbc.sql(SELECT + """
				WHERE s.user_id = :u AND s.hobby_id = :hobby AND (:section = '' OR s.section = :section)
				GROUP BY s.id ORDER BY s.last_at DESC, s.id LIMIT :limit OFFSET :offset
				""")
			.param("u", userId)
			.param("hobby", hobbyId)
			.param("section", only)
			.param("limit", PAGE + 1)
			.param("offset", Math.clamp(page, 0, 1000) * PAGE)
			.query(this::row)
			.list();
		List<Row> shown = rows.subList(0, Math.min(PAGE, rows.size()));
		Map<UUID, CollectionItemRef> cards = cards(shown.stream().map(Row::best).toList());
		return new ScanSessionPage(shown.stream().map(r -> view(r, cards)).toList(), rows.size() > PAGE);
	}

	@Transactional(readOnly = true)
	ScanSessionDetail get(UUID userId, UUID id) {
		Row row = row(userId, id);
		List<CardRow> rows = jdbc.sql("""
				SELECT c.id, c.item_id, c.pack, c.language, c.value_cents, c.created_at, p.id IS NOT NULL, coalesce(p.sure, true)
				FROM scan_session_cards c LEFT JOIN card_scans p ON p.id = c.id
				WHERE c.session_id = :id ORDER BY c.pack, c.created_at, c.id
				""")
			.param("id", id)
			.query((rs, n) -> new CardRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4),
					rs.getObject(5, Long.class), rs.getTimestamp(6).toInstant(), rs.getBoolean(7), rs.getBoolean(8)))
			.list();
		Map<UUID, CollectionItemRef> cards = cards(rows.stream().map(CardRow::itemId).toList());
		return new ScanSessionDetail(view(row, cards), rows.stream().map(r -> {
			CollectionItemRef card = r.itemId() == null ? null : cards.get(r.itemId());
			return new ScanSessionCardView(r.id(), card, r.pack(), r.language(), r.valueCents(),
					card == null ? null : euros(card.market()), r.pending(), r.sure(), r.createdAt());
		}).toList());
	}

	ScanSessionView edit(UUID userId, UUID id, ScanSessionEdit r) {
		jdbc.sql("UPDATE scan_sessions SET name = :name, cost_cents = :cost WHERE id = :id AND user_id = :u")
			.param("name", r.name() == null || r.name().isBlank() ? null : r.name().strip(), java.sql.Types.VARCHAR)
			.param("cost", r.costCents(), java.sql.Types.BIGINT)
			.param("id", id)
			.param("u", userId)
			.update();
		Row row = row(userId, id);
		return view(row, cards(row.best() == null ? List.of() : List.of(row.best())));
	}

	/** Solo el recuerdo: las cartas siguen en la colección. */
	void delete(UUID userId, UUID id) {
		jdbc.sql("DELETE FROM scan_sessions WHERE id = :id AND user_id = :u").param("id", id).param("u", userId).update();
	}

	private Row row(UUID userId, UUID id) {
		return jdbc.sql(SELECT + "WHERE s.id = :id AND s.user_id = :u GROUP BY s.id")
			.param("id", id)
			.param("u", userId)
			.query(this::row)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Scan session"));
	}

	private Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Row(rs.getObject("id", UUID.class), rs.getObject("hobby_id", UUID.class), rs.getString("section"),
				rs.getBoolean("opening"), rs.getString("name"), rs.getObject("cost_cents", Long.class),
				rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("last_at").toInstant(), rs.getInt("cards"),
				rs.getInt("packs"), rs.getLong("total"), rs.getObject("best", UUID.class));
	}

	private static ScanSessionView view(Row r, Map<UUID, CollectionItemRef> cards) {
		return new ScanSessionView(r.id(), r.opening(), r.name(), r.costCents(), r.startedAt(), r.lastAt(), r.cards(), r.packs(),
				r.valueCents(), r.best() == null ? null : cards.get(r.best()));
	}

	private Map<UUID, CollectionItemRef> cards(List<UUID> ids) {
		return refs.summaries(ids.stream().filter(Objects::nonNull).collect(Collectors.toSet()))
			.values()
			.stream()
			.filter(ItemSummary::published)
			.collect(Collectors.toMap(ItemSummary::id, refs::ref));
	}

}
