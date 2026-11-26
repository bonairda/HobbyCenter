package com.hobbycenter.shops.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileReferences;

/** Logos de tiendas (para la limpieza de huérfanos de Files). */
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
		return new HashSet<>(jdbc.sql("SELECT logo_file_id FROM shops WHERE logo_file_id IN (:ids)")
			.param("ids", fileIds)
			.query(UUID.class)
			.list());
	}

}
