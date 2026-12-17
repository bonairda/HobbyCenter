package com.hobbycenter.shops.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileReferences;

/** Logos de tiendas y fotos de sus productos propios (para la limpieza de huérfanos de Files). */
@Component
class ShopsFileReferences implements FileReferences {

	private final JdbcClient jdbc;

	ShopsFileReferences(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<UUID> inUse(Collection<UUID> fileIds) {
		if (fileIds.isEmpty()) {
			return Set.of();
		}
		Set<UUID> used = new HashSet<>(jdbc.sql("SELECT logo_file_id FROM shops WHERE logo_file_id IN (:ids)")
			.param("ids", fileIds)
			.query(UUID.class)
			.list());
		// Fotos de los productos propios (ADR-140)
		used.addAll(jdbc.sql("""
				SELECT DISTINCT f.id::uuid FROM shop_products p, jsonb_array_elements_text(p.photo_file_ids) AS f(id)
				WHERE p.photo_file_ids <> '[]'::jsonb AND f.id IN (:ids)
				""").param("ids", fileIds.stream().map(UUID::toString).toList()).query(UUID.class).list());
		return used;
	}

}
