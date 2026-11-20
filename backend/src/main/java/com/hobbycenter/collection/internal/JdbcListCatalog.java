package com.hobbycenter.collection.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.ListCatalog;

@Component
class JdbcListCatalog implements ListCatalog {

	private final JdbcClient jdbc;

	JdbcListCatalog(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Map<UUID, String> names(Collection<UUID> listIds) {
		return query(listIds, "");
	}

	@Override
	public Map<UUID, String> publicNames(Collection<UUID> listIds) {
		return query(listIds, " AND visibility = 'PUBLIC'");
	}

	private Map<UUID, String> query(Collection<UUID> listIds, String filter) {
		Map<UUID, String> names = new HashMap<>();
		if (!listIds.isEmpty()) {
			jdbc.sql("SELECT id, name FROM user_lists WHERE id IN (:ids) AND deleted_at IS NULL" + filter)
				.param("ids", listIds)
				.query((rs, n) -> names.put(rs.getObject("id", UUID.class), rs.getString("name")))
				.list();
		}
		return names;
	}

}
