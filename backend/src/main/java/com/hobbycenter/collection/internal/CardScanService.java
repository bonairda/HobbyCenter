package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.collection.internal.ScanSessionService.ScanSessionRef;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.ObjectMapper;

/**
 * Cartas leídas con el escáner (ADR-214): cada una entra sola en la colección y queda por revisar. Hay
 * una fila por copia escaneada, así que se puede deshacer, cambiar de carta o de idioma sin tocar las
 * demás copias. Al revisarla, la fila desaparece y la carta es una más.
 */
@Service
@Transactional
class CardScanService {

	/** Por revisar a la vez, por persona. */
	static final int MAX_PENDING = 3000;

	private static final int MAX_ALTERNATIVES = 10;

	private final JdbcClient jdbc;

	private final CollectionService collection;

	private final UserItemRepository userItems;

	private final ItemCatalog catalog;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final ScanSessionService sessions;

	private final ObjectMapper json;

	private final Clock clock;

	CardScanService(JdbcClient jdbc, CollectionService collection, UserItemRepository userItems, ItemCatalog catalog,
			ItemRefs refs, HobbyRules rules, ScanSessionService sessions, ObjectMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.collection = collection;
		this.userItems = userItems;
		this.catalog = catalog;
		this.refs = refs;
		this.rules = rules;
		this.sessions = sessions;
		this.json = json;
		this.clock = clock;
	}

	/**
	 * @param id lo pone el móvil: repetir el envío no añade otra copia
	 * @param itemId la carta; null si no se sabe cuál de las alternativas es
	 * @param language null = el que la persona tenga elegido para sus cartas
	 * @param session en qué tanda del historial entra (ADR-357); null = en ninguna
	 * @param read lo que se leyó en ella: nombre y número (ADR-361)
	 */
	record CardScanRequest(@NotNull UUID id, UUID itemId, @Size(max = MAX_ALTERNATIVES) List<UUID> alternatives,
			String language, UserItem.Condition condition, boolean sure, @Valid ScanSessionRef session,
			@Size(max = 120) String read) {
	}

	/** Lo que se corrige al revisar; null = no se cambia. */
	record CardScanChange(@NotNull @Size(min = 1, max = MAX_PENDING) List<UUID> ids, UUID itemId, String language,
			UserItem.Condition condition) {
	}

	/** Las que ya están revisadas: por id o todas las de un item. */
	record CardScanReview(@Size(max = MAX_PENDING) List<UUID> ids, UUID itemId) {
	}

	/** Una de las que puede ser, con lo que la distingue de las demás (ADR-361). */
	record CardOptionView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby, String coverUrl, String detail, ItemCatalog.MarketPrice market,
			String rarity, String cardType, String artist) {
	}

	/**
	 * @param copies cuántas copias de esa carta hay ya en la colección
	 * @param read lo que se leyó en ella
	 */
	record CardScanView(@Schema(requiredMode = REQUIRED) UUID id, CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) List<CardOptionView> alternatives, String language, String condition,
			@Schema(requiredMode = REQUIRED) boolean sure, @Schema(requiredMode = REQUIRED) int copies,
			@Schema(requiredMode = REQUIRED) Instant createdAt, String read) {
	}

	private record Row(UUID id, UUID itemId, List<UUID> alternatives, String language, String condition, boolean sure,
			Instant createdAt, String read) {
	}

	CardScanView add(UUID userId, CardScanRequest r) {
		lock(userId);
		List<Row> already = rows(userId, List.of(r.id()));
		if (!already.isEmpty()) {
			return views(already, userId).getFirst();
		}
		String language = language(r.language());
		List<UUID> alternatives = r.alternatives() == null ? List.of()
				: r.alternatives().stream().filter(Objects::nonNull).distinct().toList();
		Set<UUID> asked = new HashSet<>(alternatives);
		if (r.itemId() != null) {
			asked.add(r.itemId());
		}
		Map<UUID, ItemSummary> items = catalog.find(asked);
		UUID any = r.itemId() != null ? r.itemId() : alternatives.stream().filter(items::containsKey).findFirst().orElse(null);
		if (any == null || !items.containsKey(any)) {
			throw r.itemId() != null ? ApiException.notFound("Item")
					: ApiException.badRequest("validation", "itemId or alternatives: required");
		}
		int pending = jdbc.sql("SELECT count(*) FROM card_scans WHERE user_id = :u").param("u", userId).query(Integer.class).single();
		if (pending >= MAX_PENDING) {
			throw ApiException.unprocessable("too-many-scans", "Review the scanned cards before adding more");
		}
		if (r.itemId() != null) {
			language = addCopy(userId, r.itemId(), language, r.condition());
		}
		int inserted = jdbc.sql("""
				INSERT INTO card_scans (id, user_id, hobby_id, item_id, alternatives, language, condition, sure, created_at, read_text)
				VALUES (:id, :u, :hobby, CAST(:item AS uuid), CAST(:alternatives AS jsonb), :language, :condition, :sure, :now, :read)
				ON CONFLICT (id) DO NOTHING
				""")
			.param("id", r.id())
			.param("u", userId)
			.param("hobby", items.get(any).hobbyId())
			.param("item", r.itemId() == null ? null : r.itemId().toString())
			.param("alternatives", json.writeValueAsString(alternatives.stream().filter(items::containsKey).toList()))
			.param("language", language)
			.param("condition", r.condition() == null ? null : r.condition().name())
			.param("sure", r.itemId() != null && r.sure())
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("read", r.read() == null || r.read().isBlank() ? null : r.read().strip(), java.sql.Types.VARCHAR)
			.update();
		if (inserted == 0) {
			// El id es de otra persona
			throw ApiException.conflict("version-conflict", "id: already used");
		}
		if (r.session() != null) {
			sessions.add(userId, r.session(), r.id(), items.get(any).hobbyId(), r.itemId(), language);
		}
		return views(rows(userId, List.of(r.id())), userId).getFirst();
	}

	/** Las que quedan por revisar de un hobby, la última la primera. */
	@Transactional(readOnly = true)
	List<CardScanView> pending(UUID userId, String hobby, String section) {
		return views(pendingRows(userId, hobby, section), userId);
	}

	/** Cuántas quedan por revisar de un hobby. */
	record PendingScansView(@Schema(requiredMode = REQUIRED) int count) {
	}

	@Transactional(readOnly = true)
	PendingScansView countPending(UUID userId, String hobby, String section) {
		return new PendingScansView(pendingRows(userId, hobby, section).size());
	}

	private List<Row> pendingRows(UUID userId, String hobby, String section) {
		UUID hobbyId = rules.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		List<Row> rows = jdbc.sql("""
				SELECT s.* FROM card_scans s
				WHERE s.user_id = :u AND s.hobby_id = :hobby AND (s.item_id IS NULL OR EXISTS (
				    SELECT 1 FROM user_items i WHERE i.user_id = s.user_id AND i.item_id = s.item_id
				                                 AND i.in_collection AND i.deleted_at IS NULL))
				ORDER BY s.created_at DESC, s.id
				""").param("u", userId).param("hobby", hobbyId).query(this::row).list();
		if (section != null && !section.isBlank()) {
			Set<UUID> in = catalog.inSection(rows.stream().map(CardScanService::reference).filter(Objects::nonNull).toList(),
					section);
			rows = rows.stream().filter(r -> in.contains(reference(r))).toList();
		}
		return rows;
	}

	/** Items con alguna copia por revisar, para marcarlos en toda la aplicación. */
	@Transactional(readOnly = true)
	List<UUID> itemsToReview(UUID userId) {
		return jdbc.sql("""
				SELECT DISTINCT s.item_id FROM card_scans s JOIN user_items u ON u.item_id = s.item_id AND u.user_id = s.user_id
				WHERE s.user_id = :u AND u.deleted_at IS NULL AND u.in_collection LIMIT 5000
				""").param("u", userId).query(UUID.class).list();
	}

	/** Corrige una o varias: la carta (sale una copia de la otra), el idioma de esa copia o su estado. */
	List<CardScanView> change(UUID userId, CardScanChange r) {
		lock(userId);
		String language = language(r.language());
		List<Row> rows = rows(userId, r.ids());
		if (r.itemId() != null && rows.size() > 1) {
			throw ApiException.badRequest("validation", "itemId: one scan at a time");
		}
		for (Row row : rows) {
			String now = language != null ? language : row.language();
			UserItem.Condition condition = r.condition() != null ? r.condition()
					: row.condition() == null ? null : UserItem.Condition.valueOf(row.condition());
			UUID item = r.itemId() != null ? r.itemId() : row.itemId();
			if (r.itemId() != null && !r.itemId().equals(row.itemId())) {
				if (row.itemId() != null) {
					removeCopy(userId, row.itemId(), row.language());
				}
				now = addCopy(userId, item, now, condition);
			}
			else if (item != null) {
				edit(userId, item, row.language(), now, r.condition());
			}
			jdbc.sql("""
					UPDATE card_scans SET item_id = :item, language = :language, condition = :condition, sure = sure OR :chosen
					WHERE id = :id
					""")
				.param("item", item, java.sql.Types.OTHER)
				.param("language", now)
				.param("condition", condition == null ? null : condition.name())
				.param("chosen", r.itemId() != null)
				.param("id", row.id())
				.update();
			sessions.change(userId, row.id(), item, now, r.itemId() != null);
		}
		return views(rows(userId, r.ids()), userId);
	}

	/** Ya están bien: dejan de estar marcadas. Las que aún no tienen carta elegida no se pueden dar por revisadas. */
	int review(UUID userId, CardScanReview r) {
		if (r.itemId() != null) {
			return reviewed(userId, jdbc.sql("DELETE FROM card_scans WHERE user_id = :u AND item_id = :item RETURNING id")
				.param("u", userId)
				.param("item", r.itemId()));
		}
		if (r.ids() == null || r.ids().isEmpty()) {
			throw ApiException.badRequest("validation", "ids or itemId: required");
		}
		return reviewed(userId,
				jdbc.sql("DELETE FROM card_scans WHERE user_id = :u AND id IN (:ids) AND item_id IS NOT NULL RETURNING id")
					.param("u", userId)
					.param("ids", r.ids()));
	}

	/** La pantalla que mira deja de preguntar por ellas (ADR-377). */
	private int reviewed(UUID userId, JdbcClient.StatementSpec delete) {
		List<UUID> done = delete.query(UUID.class).list();
		sessions.reviewed(userId, done);
		return done.size();
	}

	/** Deshacer: sale esa copia de la colección. Repetirlo no quita otra. */
	void undo(UUID userId, UUID id) {
		lock(userId);
		for (Row row : rows(userId, List.of(id))) {
			if (row.itemId() != null) {
				removeCopy(userId, row.itemId(), row.language());
			}
			jdbc.sql("DELETE FROM card_scans WHERE id = :id").param("id", id).update();
			sessions.remove(userId, id);
		}
	}

	// --- Copias en la colección -----------------------------------------------------------

	/** @return el idioma con el que ha quedado la copia: el dado o el habitual de la persona */
	private String addCopy(UUID userId, UUID itemId, String language, UserItem.Condition condition) {
		UserItem now = userItems.find(userId, itemId).filter(UserItem::isInCollection).orElse(null);
		int quantity = now == null ? 1 : now.getQuantity() + 1;
		Map<String, Integer> before = now == null ? Map.of() : Map.copyOf(now.getLanguages());
		Map<String, Integer> languages = null;
		if (language != null) {
			languages = new TreeMap<>(before);
			languages.merge(language, 1, Integer::sum);
		}
		// El estado es uno por carta: el de las copias que ya había no se pisa
		var saved = collection.saveByHand(userId, itemId,
				patch(true, quantity, now == null || now.getCondition() == null ? condition : null, languages), false, null);
		if (language != null) {
			return saved.languages().containsKey(language) ? language : null;
		}
		return saved.languages()
			.entrySet()
			.stream()
			.filter(e -> e.getValue() > before.getOrDefault(e.getKey(), 0))
			.map(Map.Entry::getKey)
			.findFirst()
			.orElse(null);
	}

	private void removeCopy(UUID userId, UUID itemId, String language) {
		UserItem now = userItems.find(userId, itemId).filter(UserItem::isInCollection).orElse(null);
		if (now == null) {
			return;
		}
		if (now.getQuantity() <= 1) {
			collection.saveByHand(userId, itemId, patch(false, null, null, null), false, null);
			return;
		}
		collection.saveByHand(userId, itemId,
				patch(null, now.getQuantity() - 1, null, move(now.getLanguages(), language, null)), false, null);
	}

	private void edit(UUID userId, UUID itemId, String from, String to, UserItem.Condition condition) {
		UserItem now = userItems.find(userId, itemId).filter(UserItem::isInCollection).orElse(null);
		if (now == null || (Objects.equals(from, to) && condition == null)) {
			return;
		}
		collection.saveByHand(userId, itemId, patch(null, now.getQuantity(), condition, move(now.getLanguages(), from, to)),
				false, null);
	}

	/** Una copia pasa de un idioma a otro (null: sin apuntar). */
	private static Map<String, Integer> move(Map<String, Integer> languages, String from, String to) {
		Map<String, Integer> out = new TreeMap<>(languages);
		if (Objects.equals(from, to)) {
			return out;
		}
		if (from != null) {
			out.computeIfPresent(from, (k, n) -> n > 1 ? n - 1 : null);
		}
		if (to != null) {
			out.merge(to, 1, Integer::sum);
		}
		return out;
	}

	private static UserItemRequest patch(Boolean inCollection, Integer quantity, UserItem.Condition condition,
			Map<String, Integer> languages) {
		return new UserItemRequest(inCollection, null, null, null, null, quantity, condition, null, null, null, null, null, null,
				null, null, null, null, null, null, languages);
	}

	private static String language(String code) {
		return code == null || code.isBlank() ? null : CardLanguages.validate(Map.of(code, 1)).keySet().iterator().next();
	}

	/** Las de una persona, de una en una: dos cartas iguales a la vez son dos copias, no una. */
	private void lock(UUID userId) {
		jdbc.sql("SELECT 1 FROM pg_advisory_xact_lock(hashtextextended('card-scans|' || :u, 0))")
			.param("u", userId.toString())
			.query(Integer.class)
			.list();
	}

	// --- Lectura --------------------------------------------------------------------------

	private static UUID reference(Row r) {
		return r.itemId() != null ? r.itemId() : r.alternatives().isEmpty() ? null : r.alternatives().getFirst();
	}

	private List<Row> rows(UUID userId, Collection<UUID> ids) {
		return jdbc.sql("SELECT * FROM card_scans WHERE user_id = :u AND id IN (:ids) ORDER BY created_at DESC, id")
			.param("u", userId)
			.param("ids", ids)
			.query(this::row)
			.list();
	}

	private Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Row(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
				List.of(json.readValue(rs.getString("alternatives"), UUID[].class)), rs.getString("language"),
				rs.getString("condition"), rs.getBoolean("sure"), rs.getTimestamp("created_at").toInstant(),
				rs.getString("read_text"));
	}

	/** Las que ya no están en la colección (se quitaron desde su ficha) no se enseñan: no hay nada que revisar. */
	private List<CardScanView> views(List<Row> rows, UUID userId) {
		Set<UUID> ids = new HashSet<>();
		rows.forEach(r -> {
			ids.addAll(r.alternatives());
			if (r.itemId() != null) {
				ids.add(r.itemId());
			}
		});
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<UUID, ItemSummary> items = refs.summaries(ids);
		Map<UUID, CollectionItemRef> cards = new java.util.HashMap<>();
		Map<UUID, CardOptionView> options = new java.util.HashMap<>();
		items.values().stream().filter(ItemSummary::published).forEach(i -> {
			cards.put(i.id(), refs.ref(i));
			options.put(i.id(), option(i, cards.get(i.id())));
		});
		Map<UUID, Integer> copies = new java.util.HashMap<>();
		jdbc.sql("""
				SELECT item_id, quantity FROM user_items
				WHERE user_id = :u AND item_id IN (:ids) AND in_collection AND deleted_at IS NULL
				""")
			.param("u", userId)
			.param("ids", ids)
			.query((rs, n) -> copies.put(rs.getObject(1, UUID.class), rs.getInt(2)))
			.list();
		List<CardScanView> out = new ArrayList<>();
		for (Row r : rows) {
			if (r.itemId() != null && (!copies.containsKey(r.itemId()) || !cards.containsKey(r.itemId()))) {
				continue;
			}
			out.add(new CardScanView(r.id(), r.itemId() == null ? null : cards.get(r.itemId()),
					r.alternatives().stream().map(options::get).filter(Objects::nonNull).toList(), r.language(), r.condition(),
					r.sure(), copies.getOrDefault(r.itemId(), 0), r.createdAt(), r.read()));
		}
		return out;
	}

	private CardOptionView option(ItemSummary item, CollectionItemRef ref) {
		// La rareza tal como la llama su juego o, si no la da, la del filtro del catálogo
		String rarity = text(item, "rarityDetail");
		return new CardOptionView(ref.id(), ref.title(), ref.hobby(), ref.coverUrl(), ref.detail(), ref.market(),
				rarity != null ? rarity : refs.label(item, "rarity"), text(item, "cardType"), text(item, "artist"));
	}

	private static String text(ItemSummary item, String attribute) {
		return item.attributes() != null && item.attributes().get(attribute) instanceof String s && !s.isBlank() ? s : null;
	}

}
