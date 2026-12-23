package com.hobbycenter.content.internal;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;

/**
 * Si el catálogo ha cambiado desde la última pasada (ADR-272): un trabajo que lo recorre entero no lo
 * hace cuando no hay nada nuevo. Lo dice el contador de cambios de PostgreSQL, sin leer la tabla.
 */
@Component
class CatalogPulse {

	private final JdbcClient jdbc;

	private final HobbyCatalog hobbies;

	private final Map<String, String> done = new ConcurrentHashMap<>();

	CatalogPulse(JdbcClient jdbc, HobbyCatalog hobbies) {
		this.jdbc = jdbc;
		this.hobbies = hobbies;
	}

	/** Hace el trabajo si algo cambió; {@code work} devuelve cuánto hizo, y con 0 queda al día. */
	void ifChanged(String job, IntSupplier work) {
		// Antes de empezar: lo que cambie mientras tanto cuenta para la próxima
		String now = mark();
		if (now.equals(done.get(job))) {
			return;
		}
		if (work.getAsInt() == 0) {
			done.put(job, now);
		}
	}

	private String mark() {
		long changes = jdbc
			.sql("SELECT coalesce(sum(n_tup_ins + n_tup_upd + n_tup_del), 0) FROM pg_stat_user_tables WHERE relid = 'items'::regclass")
			.query(Long.class)
			.single();
		return changes + "|" + hobbies.contentTypes().hashCode() + "|" + hobbies.publicContentTypes().hashCode();
	}

}
