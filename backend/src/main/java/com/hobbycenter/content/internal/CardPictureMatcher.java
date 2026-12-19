package com.hobbycenter.content.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Busca la carta por su dibujo (ADR-159): compara la huella de la foto con las de las
 * portadas del catálogo de ese hobby y sección. Las huellas se tienen en memoria unos
 * minutos ({@link #KEEP}); una portada nueva entra en la siguiente carga.
 *
 * <p>
 * Primero se compara la huella gruesa con todas y luego la fina con las
 * {@link #SHORTLIST} mejores. Es seguro ({@link Result#confident}) cuando el mejor se
 * parece bastante y nada con otro dibujo se le acerca; las reimpresiones con el mismo dibujo
 * salen juntas en {@link Result#sameArt} y las separa el pie de la carta.
 */
@Component
class CardPictureMatcher {

	/** Tiempo que se usan las huellas cargadas antes de volver a leerlas. */
	static final Duration KEEP = Duration.ofMinutes(5);

	/** Candidatos que pasan de la comparación gruesa a la fina. */
	static final int SHORTLIST = 200;

	/** Candidatos que se devuelven. */
	static final int RESULTS = 10;

	/** Parecido mínimo para devolver un candidato. */
	static final double MIN_SCORE = 0.55;

	/** Parecido para darlo por reconocido (si además ninguno de otro dibujo se acerca). */
	static final double CONFIDENT = 0.75;

	/** Distancia mínima con el primero de otro dibujo para darlo por reconocido. */
	static final double MARGIN = 0.10;

	/** Dentro de esta distancia del mejor, es el mismo dibujo (reimpresiones). */
	static final double SAME_ART = 0.03;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final Map<String, Loaded> loaded = new ConcurrentHashMap<>();

	CardPictureMatcher(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	record Candidate(UUID id, double score) {
	}

	/**
	 * @param candidates los más parecidos, de más a menos
	 * @param sameArt los que tienen el mismo dibujo que el primero (él incluido)
	 * @param confident el dibujo es ese con seguridad
	 */
	record Result(List<Candidate> candidates, Set<UUID> sameArt, boolean confident) {

		static final Result NONE = new Result(List.of(), Set.of(), false);

		double scoreOf(UUID id) {
			return candidates.stream().filter(c -> c.id().equals(id)).mapToDouble(Candidate::score).findFirst().orElse(0);
		}

	}

	Result match(List<UUID> types, String sectionAttr, String section, CardPicture.Query query) {
		if (query == null || types.isEmpty()) {
			return Result.NONE;
		}
		Loaded catalog = catalog(types, sectionAttr, section);
		double[] coarse = new double[catalog.ids().length];
		for (int i = 0; i < catalog.ids().length; i++) {
			coarse[i] = query.coarseScore(catalog.prints()[i]);
		}
		PriorityQueue<Integer> shortlist = new PriorityQueue<>(Comparator.comparingDouble(i -> coarse[i]));
		for (int i = 0; i < catalog.ids().length; i++) {
			shortlist.add(i);
			if (shortlist.size() > SHORTLIST) {
				shortlist.poll();
			}
		}
		List<Candidate> scored = new ArrayList<>();
		for (int i : shortlist) {
			double s = query.fineScore(catalog.prints()[i]);
			if (s >= MIN_SCORE) {
				scored.add(new Candidate(catalog.ids()[i], s));
			}
		}
		scored.sort(Comparator.comparingDouble(Candidate::score).reversed().thenComparing(Candidate::id));
		if (scored.isEmpty()) {
			return Result.NONE;
		}
		double best = scored.getFirst().score();
		Set<UUID> sameArt = new LinkedHashSet<>();
		double otherArt = 0;
		for (Candidate c : scored) {
			if (c.score() >= best - SAME_ART) {
				sameArt.add(c.id());
			}
			else {
				otherArt = Math.max(otherArt, c.score());
			}
		}
		boolean confident = best >= CONFIDENT && otherArt <= best - MARGIN;
		return new Result(List.copyOf(scored.subList(0, Math.min(RESULTS, scored.size()))), sameArt, confident);
	}

	private Loaded catalog(List<UUID> types, String sectionAttr, String section) {
		String key = types.stream().map(UUID::toString).sorted().toList() + "|" + sectionAttr + "|" + section;
		Instant now = clock.instant();
		Loaded current = loaded.get(key);
		if (current != null && current.loadedAt().plus(KEEP).isAfter(now)) {
			return current;
		}
		List<Object[]> rows = jdbc.sql("""
				SELECT p.item_id, p.fine, p.coarse FROM item_pictures p JOIN items i ON i.id = p.item_id
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)
				  AND p.file_id = i.cover_file_id AND p.fine IS NOT NULL AND p.coarse IS NOT NULL
				  AND (CAST(:sectionAttr AS text) IS NULL OR i.attributes ->> CAST(:sectionAttr AS text) = :section)
				""")
			.param("types", types)
			.param("sectionAttr", sectionAttr)
			.param("section", section)
			.query((rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getBytes(2), rs.getBytes(3) })
			.list();
		UUID[] ids = new UUID[rows.size()];
		CardPicture.Print[] prints = new CardPicture.Print[rows.size()];
		for (int i = 0; i < rows.size(); i++) {
			ids[i] = (UUID) rows.get(i)[0];
			prints[i] = new CardPicture.Print((byte[]) rows.get(i)[1], (byte[]) rows.get(i)[2]);
		}
		Loaded fresh = new Loaded(ids, prints, now);
		loaded.put(key, fresh);
		return fresh;
	}

	/** Olvida lo cargado (tests, o tras calcular huellas nuevas). */
	void forget() {
		loaded.clear();
	}

	/** Huellas cargadas de un hobby y sección; solo se leen. */
	private record Loaded(UUID[] ids, CardPicture.Print[] prints, Instant loadedAt) {
	}

}
