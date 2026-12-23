package com.hobbycenter.content.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.shared.cluster.ClusterLock;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Busca en segundo plano los posibles duplicados del catálogo (ADR-192): compara cada item publicado
 * con los de su tipo una sola vez, y otra si cambia algo suyo. Los candidatos son los que se llaman
 * parecido o comparten código de barras; si son el mismo lo dice {@link DuplicateEvidence} (ADR-235).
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

	/** Lo que decide si dos items son el mismo: si cambia, hay que volver a compararlo. Los precios y notas, no. */
	private static final String FINGERPRINT = """
			md5(concat_ws('|', i.content_type_id, i.title, i.title_i18n, i.release_date, i.cover_file_id,
			    i.attributes - CAST('{%s}' AS text[])))""".formatted(String.join(",", new java.util.TreeSet<>(DuplicateEvidence.VOLATILE.stream()
				.filter(k -> !java.util.Set.of("year", "aliases", "originalTitle").contains(k)).toList())));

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

	private final CatalogPulse pulse;

	private final CoverPictures pictures;

	private final JsonMapper json;

	DuplicateIndex(JdbcClient jdbc, HobbyCatalog catalog, ItemConflicts conflicts, TransactionTemplate tx,
			Clock clock, CoverPictures pictures, JsonMapper json, CatalogPulse pulse) {
		this.pictures = pictures;
		this.json = json;
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.conflicts = conflicts;
		this.tx = tx;
		this.clock = clock;
		this.pulse = pulse;
	}

	@Scheduled(initialDelayString = "${hobbycenter.content.duplicates-initial-delay-ms:120000}",
			fixedDelayString = "${hobbycenter.content.duplicates-delay-ms:120000}")
	void scheduled() {
		ClusterLock.exclusively("content.duplicates", BUDGET.plusMinutes(2),
				() -> pulse.ifChanged("content.duplicates", this::indexPending));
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
			.query(Long.class)
			.single();
	}

	private void check(Pending p, String groupings) {
		jdbc.sql("DELETE FROM item_duplicates WHERE item_id = :id OR other_id = :id").param("id", p.id()).update();
		// Los que se llaman parecido en cualquier idioma o comparten código de barras; una consulta por
		// camino, para que cada una use su índice
		List<Candidate> all = jdbc.sql("""
				WITH a AS (SELECT * FROM items WHERE id = :id), found AS MATERIALIZED (
				  SELECT a.id FROM a
				  UNION
				  SELECT b.id FROM a JOIN items b ON hc_unaccent(lower(b.title)) % hc_unaccent(lower(a.title))
				  UNION
				  SELECT b.id FROM a JOIN items b ON hc_unaccent(lower(b.title)) % hc_unaccent(lower(a.title_i18n ->> 'es'))
				  UNION
				  SELECT b.id FROM a JOIN items b ON hc_unaccent(lower(b.title_i18n ->> 'es')) % hc_unaccent(lower(a.title))
				   AND b.title_i18n ->> 'es' IS NOT NULL
				  UNION
				  SELECT c.item_id FROM item_codes mine JOIN item_codes c ON c.code = mine.code WHERE mine.item_id = :id
				)
				SELECT b.id, b.content_type_id, b.title, b.title_i18n, b.attributes, b.release_date, b.cover_file_id,
				       ARRAY(SELECT code FROM item_codes c WHERE c.item_id = b.id) AS codes,
				       ARRAY(SELECT lower(label) FROM item_editions e WHERE e.item_id = b.id AND e.deleted_at IS NULL) AS editions,
				       ARRAY(SELECT tag_id::text FROM item_tags t WHERE t.item_id = b.id) AS tags
				FROM a CROSS JOIN found JOIN items b ON b.id = found.id AND b.content_type_id = a.content_type_id
				WHERE b.id = a.id OR (b.deleted_at IS NULL AND b.status = 'PUBLISHED'
				  AND NOT hc_item_conflict(a.release_date, a.attributes, b.release_date, b.attributes,
				                           CAST(:groupings AS jsonb) -> a.content_type_id::text))
				""").param("id", p.id()).param("groupings", groupings).query(this::candidate).list();
		all.stream().filter(c -> c.id().equals(p.id())).findFirst().ifPresent(mine -> {
			List<AttributeDef> schema = catalog.publishedSchema(mine.type()).map(s -> s.attributes()).orElse(List.of());
			for (Candidate other : all) {
				if (other == mine) {
					continue;
				}
				DuplicateEvidence.Verdict v = DuplicateEvidence.compare(mine.facts(), other.facts(), schema,
						() -> pictures.similarity(mine.cover(), other.cover()));
				if (v.isDuplicate()) {
					jdbc.sql("""
							INSERT INTO item_duplicates (item_id, other_id, similarity, same, different)
							VALUES (LEAST(CAST(:a AS uuid), CAST(:b AS uuid)), GREATEST(CAST(:a AS uuid), CAST(:b AS uuid)), :score,
							        string_to_array(:same, ','), string_to_array(:different, ','))
							ON CONFLICT DO NOTHING
							""")
						.param("a", mine.id())
						.param("b", other.id())
						.param("score", v.score())
						.param("same", String.join(",", v.same()))
						.param("different", String.join(",", v.different()))
						.update();
				}
			}
		});
		jdbc.sql("""
				INSERT INTO item_duplicate_checks (item_id, fingerprint)
				SELECT id, :fingerprint FROM items WHERE id = :id
				ON CONFLICT (item_id) DO UPDATE SET fingerprint = EXCLUDED.fingerprint
				""").param("id", p.id()).param("fingerprint", p.fingerprint()).update();
	}

	private record Candidate(UUID id, UUID type, UUID cover, DuplicateEvidence.Facts facts) {
	}

	private Candidate candidate(ResultSet rs, int row) throws SQLException {
		Map<String, Object> attributes = json.readValue(rs.getString("attributes"), new TypeReference<>() {
		});
		Map<String, String> titles = json.readValue(rs.getString("title_i18n"), new TypeReference<>() {
		});
		return new Candidate(rs.getObject("id", UUID.class), rs.getObject("content_type_id", UUID.class),
				rs.getObject("cover_file_id", UUID.class),
				new DuplicateEvidence.Facts(DuplicateEvidence.names(rs.getString("title"), titles, attributes),
						rs.getObject("release_date", LocalDate.class), attributes, texts(rs, "codes"), texts(rs, "editions"),
						texts(rs, "tags")));
	}

	private static Set<String> texts(ResultSet rs, String column) throws SQLException {
		return Set.of((String[]) rs.getArray(column).getArray());
	}

}
