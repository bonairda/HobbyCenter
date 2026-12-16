package com.hobbycenter.collection.internal;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.ActivityLogged;
import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Diario de actividad (ADR-102): cada partida, lectura, visionado o sesión de un item, con fecha,
 * duración, con quién y quién ganó, y notas. Privado por defecto; si es público sale en la actividad.
 */
@Service
public class JournalService {

	static final int MAX_ENTRIES = 500;

	static final int MAX_PLAYERS = 20;

	enum Kind {

		PLAY, READ, WATCH, SESSION

	}

	record Player(String name, boolean winner) {
	}

	record Entry(UUID id, UUID itemId, UUID hobbyId, Kind kind, LocalDate day, Integer durationMinutes,
			List<Player> players, String notes, UserItem.Visibility visibility, Instant createdAt) {
	}

	record EntryData(UUID itemId, Kind kind, LocalDate day, Integer durationMinutes, List<Player> players, String notes,
			UserItem.Visibility visibility) {
	}

	record EntryWithItem(Entry entry, CollectionItemRef item) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ItemCatalog items;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final ContentGuard guard;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	JournalService(JdbcClient jdbc, JsonMapper json, ItemCatalog items, ItemRefs refs, HobbyRules rules,
			ContentGuard guard, ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.items = items;
		this.refs = refs;
		this.rules = rules;
		this.guard = guard;
		this.events = events;
		this.clock = clock;
	}

	/** Entradas de la persona (las más recientes primero), filtradas por hobby, item o año. */
	@Transactional(readOnly = true)
	List<EntryWithItem> list(UUID userId, String hobby, String section, UUID itemId, Integer year) {
		StringBuilder sql = new StringBuilder("SELECT * FROM activity_logs WHERE user_id = :u");
		Map<String, Object> params = new java.util.HashMap<>();
		params.put("u", userId);
		if (hobby != null && !hobby.isBlank()) {
			HobbySummary h = rules.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby"));
			sql.append(" AND hobby_id = :h");
			params.put("h", h.id());
		}
		if (section != null && !section.isBlank()) {
			java.util.Set<UUID> in = items.inSection(
					jdbc.sql("SELECT DISTINCT item_id FROM activity_logs WHERE user_id = :u").param("u", userId).query(UUID.class).list(),
					section);
			if (in.isEmpty()) {
				return List.of();
			}
			sql.append(" AND item_id IN (:sectionItems)");
			params.put("sectionItems", in);
		}
		if (itemId != null) {
			sql.append(" AND item_id = :i");
			params.put("i", itemId);
		}
		if (year != null) {
			sql.append(" AND day >= :from AND day < :to");
			params.put("from", Date.valueOf(LocalDate.of(year, 1, 1)));
			params.put("to", Date.valueOf(LocalDate.of(year + 1, 1, 1)));
		}
		sql.append(" ORDER BY day DESC, created_at DESC LIMIT ").append(MAX_ENTRIES);
		List<Entry> entries = jdbc.sql(sql.toString()).params(params).query(this::map).list();
		Map<UUID, ItemSummary> summaries = refs.summaries(entries.stream().map(Entry::itemId).distinct().toList());
		List<EntryWithItem> out = new ArrayList<>();
		for (Entry e : entries) {
			ItemSummary s = summaries.get(e.itemId());
			if (s != null) {
				out.add(new EntryWithItem(e, refs.ref(s)));
			}
		}
		return out;
	}

	@Transactional
	EntryWithItem create(UUID userId, EntryData d) {
		ItemSummary item = validItem(d.itemId());
		Clean c = clean(userId, d);
		UUID id = Ids.newId();
		Instant now = clock.instant();
		jdbc.sql("""
				INSERT INTO activity_logs (id, user_id, item_id, hobby_id, kind, day, duration_minutes, players, notes,
				                           visibility, created_at, updated_at)
				VALUES (:id, :u, :item, :hobby, :kind, :day, :minutes, :players, :notes, :vis, :now, :now)
				""")
			.param("id", id)
			.param("u", userId)
			.param("item", item.id())
			.param("hobby", item.hobbyId())
			.param("kind", c.kind().name())
			.param("day", Date.valueOf(c.day()))
			.param("minutes", d.durationMinutes())
			.param("players", c.playersJson())
			.param("notes", c.notes())
			.param("vis", c.visibility().name())
			.param("now", Timestamp.from(now))
			.update();
		if (c.visibility() == UserItem.Visibility.PUBLIC && c.notes() != null) {
			guard.published(userId, ContentGuard.Kind.JOURNAL, id, c.notes());
		}
		events.publishEvent(new ActivityLogged(userId, id, item.id(), item.hobbyId(), c.kind().name(), c.day(),
				c.visibility() == UserItem.Visibility.PUBLIC));
		return new EntryWithItem(find(userId, id), refs.ref(item));
	}

	@Transactional
	EntryWithItem update(UUID userId, UUID id, EntryData d) {
		Entry before = find(userId, id);
		ItemSummary item = d.itemId() == null || d.itemId().equals(before.itemId())
				? items.find(before.itemId()).orElseThrow(() -> ApiException.notFound("Item")) : validItem(d.itemId());
		Clean c = clean(userId, d);
		jdbc.sql("""
				UPDATE activity_logs SET item_id = :item, hobby_id = :hobby, kind = :kind, day = :day,
				       duration_minutes = :minutes, players = :players, notes = :notes, visibility = :vis, updated_at = :now
				WHERE id = :id AND user_id = :u
				""")
			.param("id", id)
			.param("u", userId)
			.param("item", item.id())
			.param("hobby", item.hobbyId())
			.param("kind", c.kind().name())
			.param("day", Date.valueOf(c.day()))
			.param("minutes", d.durationMinutes())
			.param("players", c.playersJson())
			.param("notes", c.notes())
			.param("vis", c.visibility().name())
			.param("now", Timestamp.from(clock.instant()))
			.update();
		// Si ahora es pública (o cambian sus notas siéndolo), pasa por la revisión preventiva como al crearla
		if (c.visibility() == UserItem.Visibility.PUBLIC && c.notes() != null
				&& (before.visibility() != UserItem.Visibility.PUBLIC || !c.notes().equals(before.notes()))) {
			guard.published(userId, ContentGuard.Kind.JOURNAL, id, c.notes());
		}
		return new EntryWithItem(find(userId, id), refs.ref(item));
	}

	@Transactional
	void delete(UUID userId, UUID id) {
		if (jdbc.sql("DELETE FROM activity_logs WHERE id = :id AND user_id = :u").param("id", id).param("u", userId)
			.update() == 0) {
			throw ApiException.notFound("Journal entry");
		}
	}

	// --- Internos -----------------------------------------------------------------------

	private record Clean(Kind kind, LocalDate day, String playersJson, String notes, UserItem.Visibility visibility) {
	}

	private Clean clean(UUID userId, EntryData d) {
		if (d.kind() == null) {
			throw ApiException.badRequest("validation", "kind: required");
		}
		LocalDate day = d.day() == null ? LocalDate.now(clock) : d.day();
		if (day.isAfter(LocalDate.now(clock).plusDays(1))) {
			throw ApiException.unprocessable("day-in-future", "The day cannot be in the future");
		}
		if (d.durationMinutes() != null && (d.durationMinutes() < 1 || d.durationMinutes() > 10_000)) {
			throw ApiException.badRequest("validation", "durationMinutes: 1-10000");
		}
		List<Player> players = d.players() == null ? List.of()
				: d.players().stream()
					.filter(p -> p != null && p.name() != null && !p.name().isBlank())
					.map(p -> new Player(p.name().strip(), p.winner()))
					.toList();
		if (players.size() > MAX_PLAYERS || players.stream().anyMatch(p -> p.name().length() > 60)) {
			throw ApiException.badRequest("validation", "players: up to 20, names up to 60 characters");
		}
		String notes = d.notes() == null || d.notes().isBlank() ? null : d.notes().strip();
		if (notes != null && notes.length() > 2000) {
			throw ApiException.badRequest("validation", "notes: up to 2000 characters");
		}
		UserItem.Visibility vis = d.visibility() == null ? UserItem.Visibility.PRIVATE : d.visibility();
		String text = String.join(" ", players.stream().map(Player::name).toList()) + (notes == null ? "" : " " + notes);
		if (!text.isBlank()) {
			guard.check(userId, ContentGuard.Kind.JOURNAL, text);
		}
		return new Clean(d.kind(), day, players.isEmpty() ? null : json.writeValueAsString(players), notes, vis);
	}

	private ItemSummary validItem(UUID itemId) {
		if (itemId == null) {
			throw ApiException.badRequest("validation", "itemId: required");
		}
		ItemSummary item = items.find(itemId).filter(ItemSummary::published)
			.orElseThrow(() -> ApiException.notFound("Item"));
		rules.contentType(item.contentTypeId())
			.filter(ContentTypeSummary::isPublic)
			.flatMap(t -> rules.activeHobby(t.hobbyId()))
			.orElseThrow(() -> ApiException.notFound("Item"));
		return item;
	}

	private Entry find(UUID userId, UUID id) {
		return jdbc.sql("SELECT * FROM activity_logs WHERE id = :id AND user_id = :u")
			.param("id", id)
			.param("u", userId)
			.query(this::map)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Journal entry"));
	}

	private Entry map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		String players = rs.getString("players");
		int minutes = rs.getInt("duration_minutes");
		Integer duration = rs.wasNull() ? null : minutes;
		return new Entry(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
				rs.getObject("hobby_id", UUID.class), Kind.valueOf(rs.getString("kind")),
				rs.getDate("day").toLocalDate(), duration,
				players == null ? List.of() : json.readValue(players, new TypeReference<List<Player>>() {
				}), rs.getString("notes"), UserItem.Visibility.valueOf(rs.getString("visibility")),
				rs.getTimestamp("created_at").toInstant());
	}

}
