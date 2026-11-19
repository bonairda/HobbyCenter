package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.shared.web.ApiException;

/** Ajustes del sistema: clave → valor JSON. */
@Service
class SettingsService implements SystemSettings {

	record Setting(String key, Object value, String description) {
	}

	private final JdbcClient jdbc;

	private final ConfigCache cache;

	SettingsService(JdbcClient jdbc, ConfigCache cache) {
		this.jdbc = jdbc;
		this.cache = cache;
	}

	@Override
	public boolean getBoolean(String key, boolean defaultValue) {
		return get(key).map(v -> v instanceof Boolean b ? b : defaultValue).orElse(defaultValue);
	}

	@Override
	@Cacheable(cacheNames = ConfigCache.SETTINGS, key = "#key")
	public Optional<Object> get(String key) {
		return jdbc.sql("SELECT value::text FROM system_settings WHERE key = :key")
			.param("key", key)
			.query(String.class)
			.optional()
			.map(Json::toObject);
	}

	List<Setting> list() {
		return jdbc.sql("SELECT key, value::text AS value, description FROM system_settings ORDER BY key")
			.query((rs, i) -> new Setting(rs.getString("key"), Json.toObject(rs.getString("value")),
					rs.getString("description")))
			.list();
	}

	@Transactional
	Setting put(String key, Object value, UUID updatedBy) {
		if (key == null || !key.matches("^[a-z][a-z0-9_.-]{1,99}$")) {
			throw ApiException.badRequest("validation", "key must be lowercase, dot separated");
		}
		jdbc.sql("""
				INSERT INTO system_settings (key, value, updated_at, updated_by)
				VALUES (:key, CAST(:value AS jsonb), now(), :by)
				ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = now(), updated_by = EXCLUDED.updated_by
				""").param("key", key).param("value", Json.write(value)).param("by", updatedBy).update();
		cache.evict();
		return list().stream().filter(s -> s.key().equals(key)).findFirst().orElseThrow();
	}

}
