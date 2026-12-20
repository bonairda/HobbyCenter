package com.hobbycenter.content.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.shared.cluster.ClusterLock;

/**
 * Busca en segundo plano los posibles duplicados del catálogo (ADR-192): compara cada item publicado
 * con los de su tipo una sola vez, y otra si cambia lo que lo distingue (título, fecha, edición…).
 * Compararlos todos al abrir la pantalla tardaba más de medio minuto con 35.000 juegos. Las parejas
 * quedan en {@code item_duplicates}; lo ya mirado, en {@code item_duplicate_checks}.
 */
@Component
class DuplicateIndex {

	private static final Logger log = LoggerFactory.getLogger(DuplicateIndex.class);

	/** Similitud de trigramas a partir de la que dos títulos se consideran posible duplicado. */
	static final double SIMILARITY = 0.6;

	/** Items por transacción. */
	static final int BATCH = 50;

	/** Tiempo máximo de una ejecución: lo que falte, en la siguiente. */
	static final Duration BUDGET = Duration.ofMinutes(3);

	/** Lo que decide si dos items son el mismo: si cambia, hay que volver a compararlo. */
	private static final String FINGERPRINT = """
			md5(concat_ws('|', i.content_type_id, i.title, i.release_date, i.attributes ->> 'year',
			    i.attributes ->> (CAST(:groupings AS jsonb) -> i.content_type_id::text ->> 'key'),
			    i.attributes ->> (CAST(:groupings AS jsonb) -> i.content_type_id::text ->> 'name'),
			    i.attributes ->> (CAST(:groupings AS jsonb) -> i.content_type_id::text ->> 'number'),
			    i.attributes ->> (CAST(:groupings AS jsonb) -> i.content_type_id::text ->> 'group')))""";

	private static final String PENDING = " FROM items i LEFT JOIN item_duplicate_checks c ON c.item_id = i.id"
			+ " WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)"
			+ " AND (c.item_id IS NULL OR c.fingerprint <> " + FINGERPRINT + ")";

	private record Pending(UUID id, String fingerprint) {
	}

	private final JdbcClient jdbc;

	private final HobbyCatalog catalog;

	private final ItemConflicts conflicts;

	private final TransactionTemplate tx;

	private final Clock clock;

	DuplicateIndex(JdbcClient jdbc, HobbyCatalog catalog, ItemConflicts conflicts, TransactionTemplate tx,
			Clock clock) {
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.conflicts = conflicts;
		this.tx = tx;
		this.clock = clock;
	}

	@Scheduled(initialDelayString = "${hobbycenter.content.duplicates-initial-delay-ms:120000}",
			fixedDelayString = "${hobbycenter.content.duplicates-delay-ms:120000}")
	void scheduled() {
		ClusterLock.exclusively("content.duplicates", BUDGET.plusMinutes(2), this::indexPending);
	}

	/** Compara lo que falta, hasta acabar o agotar {@link #BUDGET}; devuelve cuántos items. */
	int indexPending() {
		List<UUID> types = catalog.contentTypes()
			.stream()
			.filter(t -> t.schemaVersion() != null)
			.map(ContentTypeSummary::id)
			.toList();
		if (types.isEmpty()) {
			return 0;
		}
		// Lo retirado se olvida: si vuelve a publicarse, se compara también con lo que llegó mientras tanto
		jdbc.sql("""
				DELETE FROM item_duplicate_checks c USING items i
				WHERE i.id = c.item_id AND (i.deleted_at IS NOT NULL OR i.status <> 'PUBLISHED')
				""").update();
		String groupings = conflicts.groupings(types);
		List<Pending> pending = jdbc.sql("SELECT i.id, " + FINGERPRINT + " AS fingerprint" + PENDING)
			.param("types", types)
			.param("groupings", groupings)
			.query((rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getString(2)))
			.list();
		Instant until = clock.instant().plus(BUDGET);
		int done = 0;
		for (int from = 0; from < pending.size() && clock.instant().isBefore(until); from += BATCH) {
			List<Pending> batch = pending.subList(from, Math.min(from + BATCH, pending.size()));
			tx.executeWithoutResult(s -> {
				// Sin esto el índice de trigramas devuelve todo lo que se parezca un 30 %
				jdbc.sql("SELECT set_config('pg_trgm.similarity_threshold', :min, true)")
					.param("min", Double.toString(SIMILARITY))
					.query(String.class)
					.single();
				batch.forEach(p -> check(p, groupings));
			});
			done += batch.size();
		}
		if (done > 0) {
			log.info("Posibles duplicados: {} items comparados, {} por comparar", done, pending.size() - done);
		}
		return done;
	}

	/** Cuántos items de esos tipos faltan por comparar. */
	long countPending(List<UUID> types) {
		return types.isEmpty() ? 0 : jdbc.sql("SELECT count(*)" + PENDING)
			.param("types", types)
			.param("groupings", conflicts.groupings(types))
			.query(Long.class)
			.single();
	}

	private void check(Pending p, String groupings) {
		jdbc.sql("DELETE FROM item_duplicates WHERE item_id = :id OR other_id = :id").param("id", p.id()).update();
		jdbc.sql("""
				INSERT INTO item_duplicates (item_id, other_id, similarity)
				SELECT LEAST(a.id, b.id), GREATEST(a.id, b.id),
				       similarity(hc_unaccent(lower(a.title)), hc_unaccent(lower(b.title)))
				FROM items a
				JOIN items b ON b.content_type_id = a.content_type_id AND b.id <> a.id
				 AND hc_unaccent(lower(b.title)) % hc_unaccent(lower(a.title))
				WHERE a.id = :id AND b.deleted_at IS NULL AND b.status = 'PUBLISHED'
				  AND NOT hc_item_conflict(a.release_date, a.attributes, b.release_date, b.attributes,
				                           CAST(:groupings AS jsonb) -> a.content_type_id::text)
				ON CONFLICT DO NOTHING
				""").param("id", p.id()).param("groupings", groupings).update();
		jdbc.sql("""
				INSERT INTO item_duplicate_checks (item_id, fingerprint)
				SELECT id, :fingerprint FROM items WHERE id = :id
				ON CONFLICT (item_id) DO UPDATE SET fingerprint = EXCLUDED.fingerprint
				""").param("id", p.id()).param("fingerprint", p.fingerprint()).update();
	}

}
