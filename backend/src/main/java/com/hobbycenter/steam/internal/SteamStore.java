package com.hobbycenter.steam.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionTransfers.Achieved;
import com.hobbycenter.collection.CollectionTransfers.PlayedDates;
import com.hobbycenter.steam.internal.SteamClient.OwnedGame;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Tablas {@code steam_*}. */
@Repository
@Transactional
class SteamStore {

	private static final TypeReference<List<AchievementDef>> DEFS = new TypeReference<>() {
	};

	private static final TypeReference<Map<String, Long>> UNLOCKED = new TypeReference<>() {
	};

	private final JdbcClient jdbc;

	private final JsonMapper json;

	SteamStore(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/** @param heartbeatAt última señal de la actualización en marcha; null = ninguna */
	record Account(UUID userId, String steamId, String name, String profileUrl, Instant linkedAt, Instant autoAddSince,
			boolean autoStatus, Instant nextSyncAt, Instant lastSyncAt, Instant heartbeatAt, String phase, int phaseDone, int phaseTotal,
			String lastError) {
	}

	/** @param achievementsMinutes minutos que llevaba al pedir los logros; null = nunca se han pedido */
	record Game(String appId, String name, UUID itemId, int minutes, int minutes2Weeks, Instant lastPlayedAt,
			Instant firstSeenAt, boolean autoAdded, int unlocked, int achievements, Integer achievementsMinutes) {
	}

	record AchievementDef(String id, Map<String, String> name, Map<String, String> description) {
	}

	// --- Clave -----------------------------------------------------------------------------

	/** Clave cifrada, o null. */
	byte[] apiKey() {
		return jdbc.sql("SELECT api_key FROM steam_settings WHERE id = 1").query((rs, n) -> Optional.ofNullable(rs.getBytes(1)))
			.single()
			.orElse(null);
	}

	void saveApiKey(byte[] key, UUID userId, Instant now) {
		jdbc.sql("UPDATE steam_settings SET api_key = :k, updated_at = :now, updated_by = :u WHERE id = 1")
			.param("k", key, java.sql.Types.BINARY)
			.param("now", ts(now))
			.param("u", userId)
			.update();
		if (key != null) {
			// Con una clave nueva, las cuentas que fallaron por la anterior no esperan a mañana
			jdbc.sql("UPDATE steam_accounts SET next_sync_at = :now, last_error = NULL WHERE last_error = :e")
				.param("now", ts(now))
				.param("e", SteamException.KEY)
				.update();
		}
	}

	long accounts() {
		return jdbc.sql("SELECT count(*) FROM steam_accounts").query(Long.class).single();
	}

	// --- Cuenta ------------------------------------------------------------------------------

	Optional<Account> account(UUID userId) {
		return jdbc.sql("SELECT * FROM steam_accounts WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> accountOf(rs))
			.optional();
	}

	Optional<UUID> ownerOf(String steamId) {
		return jdbc.sql("SELECT user_id FROM steam_accounts WHERE steam_id = :s").param("s", steamId).query(UUID.class).optional();
	}

	void link(UUID userId, String steamId, String name, String profileUrl, Instant now) {
		jdbc.sql("""
				INSERT INTO steam_accounts (user_id, steam_id, name, profile_url, linked_at, next_sync_at)
				VALUES (:u, :s, :n, :p, :now, :now)
				""")
			.param("u", userId)
			.param("s", steamId)
			.param("n", name)
			.param("p", profileUrl)
			.param("now", ts(now))
			.update();
	}

	/** Borra la cuenta y, con ella, sus juegos y sus horas. */
	boolean unlink(UUID userId) {
		return jdbc.sql("DELETE FROM steam_accounts WHERE user_id = :u").param("u", userId).update() > 0;
	}

	void rename(UUID userId, String name, String profileUrl) {
		jdbc.sql("UPDATE steam_accounts SET name = :n, profile_url = :p WHERE user_id = :u")
			.param("n", name)
			.param("p", profileUrl)
			.param("u", userId)
			.update();
	}

	void autoAdd(UUID userId, Instant since) {
		jdbc.sql("UPDATE steam_accounts SET auto_add_since = :s WHERE user_id = :u")
			.param("s", ts(since), java.sql.Types.TIMESTAMP)
			.param("u", userId)
			.update();
	}

	void autoStatus(UUID userId, boolean on) {
		jdbc.sql("UPDATE steam_accounts SET auto_status = :on WHERE user_id = :u").param("on", on).param("u", userId).update();
	}

	void requestSync(UUID userId, Instant now) {
		jdbc.sql("UPDATE steam_accounts SET next_sync_at = :now WHERE user_id = :u AND next_sync_at > :now")
			.param("now", ts(now))
			.param("u", userId)
			.update();
	}

	/**
	 * Toma la siguiente cuenta que toca actualizar. Una actualización sin señales desde {@code stale} se
	 * da por cortada (se apagó el servidor) y se vuelve a empezar.
	 */
	Optional<Account> claim(Instant now, Instant stale) {
		return jdbc.sql("""
				UPDATE steam_accounts SET heartbeat_at = :now, phase = 'GAMES', phase_done = 0, phase_total = 0
				WHERE user_id = (SELECT user_id FROM steam_accounts
				                 WHERE next_sync_at <= :now AND (heartbeat_at IS NULL OR heartbeat_at < :stale)
				                 ORDER BY next_sync_at LIMIT 1 FOR UPDATE SKIP LOCKED)
				RETURNING *
				""").param("now", ts(now)).param("stale", ts(stale)).query((rs, n) -> accountOf(rs)).optional();
	}

	/** @return false si la cuenta ya no está (la han desvinculado a mitad) */
	boolean progress(UUID userId, String steamId, String phase, int done, int total, Instant now) {
		return jdbc.sql("""
				UPDATE steam_accounts SET heartbeat_at = :now, phase = :p, phase_done = :d, phase_total = :t
				WHERE user_id = :u AND steam_id = :s
				""")
			.param("now", ts(now))
			.param("p", phase)
			.param("d", done)
			.param("t", total)
			.param("u", userId)
			.param("s", steamId)
			.update() > 0;
	}

	/** @param error null = ha ido bien */
	void finish(UUID userId, String steamId, String error, Instant next, Instant now) {
		jdbc.sql("""
				UPDATE steam_accounts SET heartbeat_at = NULL, phase = NULL, phase_done = 0, phase_total = 0,
				  next_sync_at = :next, last_error = :e,
				  last_sync_at = CASE WHEN CAST(:e AS varchar) IS NULL THEN :now ELSE last_sync_at END
				WHERE user_id = :u AND steam_id = :s
				""")
			.param("next", ts(next))
			.param("e", error, java.sql.Types.VARCHAR)
			.param("now", ts(now))
			.param("u", userId)
			.param("s", steamId)
			.update();
	}

	// --- Juegos -------------------------------------------------------------------------------

	private static final String GAMES = """
			SELECT g.app_id, g.name, a.item_id, g.minutes, g.minutes_2weeks, g.last_played_at, g.first_seen_at, g.auto_added,
			       g.unlocked_count, g.achievement_count, g.achievements_minutes
			FROM steam_games g JOIN steam_apps a ON a.app_id = g.app_id WHERE g.user_id = :u
			""";

	List<Game> games(UUID userId) {
		return jdbc.sql(GAMES).param("u", userId).query((rs, n) -> gameOf(rs)).list();
	}

	Optional<Game> game(UUID userId, String appId) {
		return jdbc.sql(GAMES + " AND g.app_id = :a").param("u", userId).param("a", appId).query((rs, n) -> gameOf(rs)).optional();
	}

	/** Juegos de la persona que son ese item (dos ediciones de Steam pueden ser la misma ficha). */
	List<Game> gamesOfItem(UUID userId, UUID itemId) {
		return jdbc.sql(GAMES + " AND a.item_id = :i ORDER BY g.minutes DESC")
			.param("u", userId)
			.param("i", itemId)
			.query((rs, n) -> gameOf(rs))
			.list();
	}

	/**
	 * Guarda los juegos de la cuenta y apunta en {@code day} los minutos nuevos. La primera vez no se
	 * apunta nada: son los de toda la vida. Los que ya no tiene (devueltos) salen de la lista.
	 */
	void saveGames(UUID userId, List<OwnedGame> owned, boolean first, LocalDate day, Instant now) {
		Map<String, Integer> before = new LinkedHashMap<>();
		jdbc.sql("SELECT app_id, minutes FROM steam_games WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> before.put(rs.getString(1), rs.getInt(2)))
			.list();
		// En orden, para que dos cuentas a la vez no se bloqueen entre sí
		for (OwnedGame g : owned.stream().sorted(java.util.Comparator.comparing(OwnedGame::appId)).toList()) {
			jdbc.sql("INSERT INTO steam_apps (app_id) VALUES (:a) ON CONFLICT DO NOTHING").param("a", g.appId()).update();
			jdbc.sql("""
					INSERT INTO steam_games (user_id, app_id, name, minutes, minutes_2weeks, last_played_at, first_seen_at)
					VALUES (:u, :a, :n, :m, :w, :l, :now)
					ON CONFLICT (user_id, app_id) DO UPDATE SET name = EXCLUDED.name, minutes = EXCLUDED.minutes,
					  minutes_2weeks = EXCLUDED.minutes_2weeks, last_played_at = EXCLUDED.last_played_at
					""")
				.param("u", userId)
				.param("a", g.appId())
				.param("n", g.name())
				.param("m", g.minutes())
				.param("w", g.minutes2Weeks())
				.param("l", ts(g.lastPlayed()), java.sql.Types.TIMESTAMP)
				.param("now", ts(now))
				.update();
			int played = g.minutes() - before.getOrDefault(g.appId(), 0);
			if (!first && played > 0) {
				jdbc.sql("""
						INSERT INTO steam_playtime (user_id, app_id, day, minutes) VALUES (:u, :a, :d, :m)
						ON CONFLICT (user_id, day, app_id) DO UPDATE SET minutes = steam_playtime.minutes + EXCLUDED.minutes
						""").param("u", userId).param("a", g.appId()).param("d", day).param("m", played).update();
			}
		}
		java.util.Set<String> now2 = new java.util.HashSet<>(owned.stream().map(OwnedGame::appId).toList());
		before.keySet()
			.stream()
			.filter(id -> !now2.contains(id))
			.forEach(id -> jdbc.sql("DELETE FROM steam_games WHERE user_id = :u AND app_id = :a")
				.param("u", userId)
				.param("a", id)
				.update());
	}

	/**
	 * Cuándo empezó y terminó cada juego (ADR-293). Steam no da la primera sesión: el inicio es el primer
	 * logro o la primera sesión apuntada aquí, si se ha visto todo lo jugado; el fin, el último logro si los
	 * tiene todos.
	 */
	List<PlayedDates> playedDates(UUID userId, java.time.ZoneId zone) {
		return jdbc.sql("""
				SELECT item_id, min(started) AS started, max(finished) AS finished FROM (
				  SELECT a.item_id, least(u.first, p.first) AS started,
				         CASE WHEN g.achievement_count > 0 AND g.unlocked_count = g.achievement_count AND NOT u.undated
				              THEN u.last END AS finished
				  FROM steam_games g JOIN steam_apps a ON a.app_id = g.app_id
				  LEFT JOIN LATERAL (
				    SELECT (to_timestamp(min(v::bigint) FILTER (WHERE v::bigint > 0)) AT TIME ZONE :zone)::date AS first,
				           (to_timestamp(max(v::bigint)) AT TIME ZONE :zone)::date AS last,
				           bool_or(v::bigint = 0) AS undated
				    FROM jsonb_each_text(coalesce(g.unlocked, '{}')::jsonb) AS x(k, v)) u ON true
				  LEFT JOIN LATERAL (
				    SELECT CASE WHEN sum(minutes) >= g.minutes THEN min(day) END AS first
				    FROM steam_playtime t WHERE t.user_id = g.user_id AND t.app_id = g.app_id) p ON true
				  WHERE g.user_id = :u AND a.item_id IS NOT NULL AND g.minutes > 0
				) d WHERE started IS NOT NULL GROUP BY item_id
				""")
			.param("u", userId)
			.param("zone", zone.getId())
			.query((rs, n) -> new PlayedDates(rs.getObject("item_id", UUID.class), rs.getObject("started", LocalDate.class),
					rs.getObject("finished", LocalDate.class)))
			.list();
	}

	/** Logros por ficha; si dos ediciones de Steam son la misma, la que más se ha completado. */
	List<Achieved> achieved(UUID userId, UUID itemId) {
		return jdbc.sql("""
				SELECT DISTINCT ON (a.item_id) a.item_id, g.unlocked_count, g.achievement_count
				FROM steam_games g JOIN steam_apps a ON a.app_id = g.app_id
				WHERE g.user_id = :u AND a.item_id IS NOT NULL AND g.achievement_count > 0
				  AND (:i::uuid IS NULL OR a.item_id = :i::uuid)
				ORDER BY a.item_id, g.unlocked_count::numeric / g.achievement_count DESC, g.achievement_count DESC
				""")
			.param("u", userId)
			.param("i", itemId, java.sql.Types.OTHER)
			.query((rs, n) -> new Achieved(rs.getObject(1, UUID.class), rs.getInt(2), rs.getInt(3)))
			.list();
	}

	void markAutoAdded(UUID userId, String appId) {
		jdbc.sql("UPDATE steam_games SET auto_added = true WHERE user_id = :u AND app_id = :a")
			.param("u", userId)
			.param("a", appId)
			.update();
	}

	/** Minutos por día desde {@code since}. */
	Map<LocalDate, Integer> playtime(UUID userId, LocalDate since) {
		Map<LocalDate, Integer> out = new LinkedHashMap<>();
		jdbc.sql("SELECT day, sum(minutes) AS m FROM steam_playtime WHERE user_id = :u AND day >= :s GROUP BY day ORDER BY day")
			.param("u", userId)
			.param("s", since)
			.query((rs, n) -> out.put(rs.getObject("day", LocalDate.class), rs.getInt("m")))
			.list();
		return out;
	}

	// --- Catálogo -------------------------------------------------------------------------------

	/** Juegos de la persona sin item y sin buscar desde {@code before}. */
	List<Game> unresolved(UUID userId, Instant before) {
		return jdbc.sql(GAMES + " AND a.item_id IS NULL AND (a.checked_at IS NULL OR a.checked_at < :b) ORDER BY g.minutes DESC, g.app_id")
			.param("u", userId)
			.param("b", ts(before))
			.query((rs, n) -> gameOf(rs))
			.list();
	}

	void resolved(String appId, UUID itemId, Instant now) {
		jdbc.sql("UPDATE steam_apps SET item_id = :i, checked_at = :now WHERE app_id = :a")
			.param("i", itemId, java.sql.Types.OTHER)
			.param("now", ts(now))
			.param("a", appId)
			.update();
	}

	/** Olvida los items que ya no existen, para volver a buscarlos. */
	void forgetItems(Collection<UUID> itemIds) {
		if (!itemIds.isEmpty()) {
			jdbc.sql("UPDATE steam_apps SET item_id = NULL WHERE item_id IN (:ids)").param("ids", itemIds).update();
		}
	}

	void moveItem(UUID from, UUID to) {
		jdbc.sql("UPDATE steam_apps SET item_id = :to WHERE item_id = :from").param("to", to).param("from", from).update();
	}

	// --- Logros ------------------------------------------------------------------------------------

	List<AchievementDef> achievementDefs(String appId) {
		return jdbc.sql("SELECT achievements FROM steam_apps WHERE app_id = :a")
			.param("a", appId)
			.query((rs, n) -> Optional.ofNullable(rs.getString(1)))
			.optional()
			.flatMap(o -> o)
			.map(s -> json.readValue(s, DEFS))
			.orElse(List.of());
	}

	void saveAchievementDefs(String appId, List<AchievementDef> defs) {
		jdbc.sql("UPDATE steam_apps SET achievements = :d WHERE app_id = :a")
			.param("d", json.writeValueAsString(defs))
			.param("a", appId)
			.update();
	}

	/** Logro → segundos en que se consiguió (0 = no se sabe cuándo). */
	Map<String, Long> unlocked(UUID userId, String appId) {
		return jdbc.sql("SELECT unlocked FROM steam_games WHERE user_id = :u AND app_id = :a")
			.param("u", userId)
			.param("a", appId)
			.query((rs, n) -> Optional.ofNullable(rs.getString(1)))
			.optional()
			.flatMap(o -> o)
			.map(s -> json.readValue(s, UNLOCKED))
			.orElse(Map.of());
	}

	void saveUnlocked(UUID userId, String appId, Map<String, Long> unlocked, int total, int minutes) {
		jdbc.sql("""
				UPDATE steam_games SET unlocked = :j, unlocked_count = :n, achievement_count = :t, achievements_minutes = :m
				WHERE user_id = :u AND app_id = :a
				""")
			.param("j", json.writeValueAsString(unlocked))
			.param("n", unlocked.size())
			.param("t", total)
			.param("m", minutes)
			.param("u", userId)
			.param("a", appId)
			.update();
	}

	// --- Internos ---------------------------------------------------------------------------------

	private static Account accountOf(ResultSet rs) throws SQLException {
		return new Account(rs.getObject("user_id", UUID.class), rs.getString("steam_id"), rs.getString("name"),
				rs.getString("profile_url"), instant(rs, "linked_at"), instant(rs, "auto_add_since"),
				rs.getBoolean("auto_status"), instant(rs, "next_sync_at"),
				instant(rs, "last_sync_at"), instant(rs, "heartbeat_at"), rs.getString("phase"), rs.getInt("phase_done"),
				rs.getInt("phase_total"), rs.getString("last_error"));
	}

	private static Game gameOf(ResultSet rs) throws SQLException {
		return new Game(rs.getString("app_id"), rs.getString("name"), rs.getObject("item_id", UUID.class), rs.getInt("minutes"),
				rs.getInt("minutes_2weeks"), instant(rs, "last_played_at"), instant(rs, "first_seen_at"),
				rs.getBoolean("auto_added"), rs.getInt("unlocked_count"), rs.getInt("achievement_count"),
				rs.getObject("achievements_minutes", Integer.class));
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp t = rs.getTimestamp(column);
		return t == null ? null : t.toInstant();
	}

	private static Timestamp ts(Instant i) {
		return i == null ? null : Timestamp.from(i);
	}

}
