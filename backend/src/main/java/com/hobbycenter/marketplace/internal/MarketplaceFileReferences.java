package com.hobbycenter.marketplace.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileReferences;

/** Ficheros que usa este módulo (para la limpieza de huérfanos de Files). */
@Component
class MarketplaceFileReferences implements FileReferences {

	private final JdbcClient jdbc;

	MarketplaceFileReferences(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<UUID> inUse(Collection<UUID> fileIds) {
		if (fileIds.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(jdbc.sql("""
				SELECT DISTINCT CAST(p AS uuid) FROM marketplace_listings, jsonb_array_elements_text(photo_file_ids) p WHERE CAST(p AS uuid) IN (:ids)
				UNION SELECT CAST(p AS uuid) FROM marketplace_shipments, jsonb_array_elements_text(photo_file_ids) p WHERE CAST(p AS uuid) IN (:ids)
				""").param("ids", fileIds).query(UUID.class).list());
	}

}
