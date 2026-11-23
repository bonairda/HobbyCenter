package com.hobbycenter.community.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileReferences;

/** Ficheros que usa este módulo (para la limpieza de huérfanos de Files). */
@Component
class CommunityFileReferences implements FileReferences {

	private final JdbcClient jdbc;

	CommunityFileReferences(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<UUID> inUse(Collection<UUID> fileIds) {
		if (fileIds.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(jdbc.sql("""
				SELECT f FROM (SELECT avatar_file_id AS f FROM communities UNION SELECT banner_file_id FROM communities) x WHERE f IN (:ids)
				""").param("ids", fileIds).query(UUID.class).list());
	}

}
