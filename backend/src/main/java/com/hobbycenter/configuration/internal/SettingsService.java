package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.shared.web.ApiException;

/** Ajustes del sistema: clave → valor JSON. */
@Service
class SettingsService implements SystemSettings {

	/**
	 * @param definition cómo se edita (null si ningún módulo lo declara)
	 * @param updatedBy id de quien lo cambió por última vez
	 */
	record Setting(String key, Object value, String description,
			com.hobbycenter.shared.admin.SettingDefinitions.SettingDefinition definition, java.time.Instant updatedAt,
			String updatedBy) {
	}

	/** @param changedBy usuario de quien lo cambió (guardado al cambiarlo) */
	record Change(UUID id, Object oldValue, Object newValue, String changedBy, java.time.Instant changedAt) {
	}

	private final java.util.Map<String, com.hobbycenter.shared.admin.SettingDefinitions.SettingDefinition> definitions;

	private final org.springframework.context.ApplicationEventPublisher events;

	private final JdbcClient jdbc;

	private final ConfigCache cache;

	/** El propio servicio a través de su proxy, para que los valores tipados usen la caché. */
	private final SystemSettings self;

	SettingsService(JdbcClient jdbc, ConfigCache cache,
			List<com.hobbycenter.shared.admin.SettingDefinitions> sources,
			org.springframework.context.ApplicationEventPublisher events,
			@org.springframework.context.annotation.Lazy SystemSettings self) {
		this.self = self;
		this.jdbc = jdbc;
		this.cache = cache;
		this.events = events;
		this.definitions = new java.util.LinkedHashMap<>();
		sources.stream()
			.flatMap(d -> d.definitions().stream())
			.forEach(d -> this.definitions.put(d.key(), d));
	}

	@Override
	public boolean getBoolean(String key, boolean defaultValue) {
		return self.get(key).map(v -> v instanceof Boolean b ? b : defaultValue).orElse(defaultValue);
	}

	@Override
	public Optional<Object> get(String key) {
		return cache.get(ConfigCache.SETTINGS, key, () -> {
			return jdbc.sql("SELECT value::text FROM system_settings WHERE key = :key")
				.param("key", key)
				.query(String.class)
				.optional()
				.map(Json::toObject);
		});
	}

	List<Setting> list() {
		return jdbc.sql("""
				SELECT s.key, s.value::text AS value, s.description, s.updated_at,
				       (SELECT c.changed_by_name FROM system_setting_changes c WHERE c.key = s.key ORDER BY c.changed_at DESC LIMIT 1) AS by_name
				FROM system_settings s ORDER BY s.key
				""")
			.query((rs, i) -> new Setting(rs.getString("key"), Json.toObject(rs.getString("value")),
					rs.getString("description"), definitions.get(rs.getString("key")),
					rs.getTimestamp("updated_at").toInstant(), rs.getString("by_name")))
			.list();
	}

	/**
	 * Cambia un ajuste existente validando su valor con la definición del módulo que lo declara
	 * (ADR-090) y guarda el cambio en el historial.
	 */
	@Transactional
	Setting put(String key, Object value, UUID updatedBy) {
		return change(key, value, updatedBy, false);
	}

	private Setting change(String key, Object value, UUID updatedBy, boolean reverted) {
		Object old = jdbc.sql("SELECT value::text FROM system_settings WHERE key = :key")
			.param("key", key)
			.query(String.class)
			.optional()
			.map(Json::toObject)
			.orElseThrow(() -> ApiException.notFound("Setting"));
		Object normalized = normalize(key, value);
		jdbc.sql("""
				UPDATE system_settings SET value = CAST(:value AS jsonb), updated_at = now(), updated_by = :by WHERE key = :key
				""").param("key", key).param("value", Json.write(normalized)).param("by", updatedBy).update();
		jdbc.sql("""
				INSERT INTO system_setting_changes (id, key, old_value, new_value, changed_by, changed_by_name, changed_at)
				VALUES (:id, :key, CAST(:old AS jsonb), CAST(:new AS jsonb), :by, :name, now())
				""")
			.param("id", com.hobbycenter.shared.Ids.newId())
			.param("key", key)
			.param("old", Json.write(old))
			.param("new", Json.write(normalized))
			.param("by", updatedBy)
			.param("name", com.hobbycenter.shared.security.CurrentUser.username().orElse(null))
			.update();
		cache.evict();
		events.publishEvent(new com.hobbycenter.configuration.ConfigurationEvents.SettingChanged(key, updatedBy, reverted));
		return list().stream().filter(s -> s.key().equals(key)).findFirst().orElseThrow();
	}

	@Transactional(readOnly = true)
	List<Change> history(String key) {
		return jdbc.sql("""
				SELECT id, old_value::text AS old, new_value::text AS new, changed_by_name, changed_at
				FROM system_setting_changes WHERE key = :key ORDER BY changed_at DESC LIMIT 50
				""")
			.param("key", key)
			.query((rs, n) -> new Change(rs.getObject("id", UUID.class), Json.toObject(rs.getString("old")),
					Json.toObject(rs.getString("new")), rs.getString("changed_by_name"),
					rs.getTimestamp("changed_at").toInstant()))
			.list();
	}

	/** Vuelve al valor que tenía el ajuste antes de un cambio del historial. */
	@Transactional
	Setting revert(String key, UUID changeId, UUID actor) {
		Object previous = jdbc.sql("SELECT old_value::text FROM system_setting_changes WHERE id = :id AND key = :key")
			.param("id", changeId)
			.param("key", key)
			.query(String.class)
			.optional()
			.map(Json::toObject)
			.orElseThrow(() -> ApiException.notFound("Change"));
		return change(key, previous, actor, true);
	}

	/** Valida y deja el valor en su forma canónica según la definición del ajuste. */
	private Object normalize(String key, Object value) {
		var def = definitions.get(key);
		if (def == null) {
			return value;
		}
		String field = "value";
		switch (def.type()) {
			case BOOLEAN -> {
				if (!(value instanceof Boolean)) {
					throw ApiException.badRequest("invalid-setting", field + ": true or false");
				}
				return value;
			}
			case INTEGER -> {
				return integer(value, def);
			}
			case DOMAIN_LIST -> {
				if (!(value instanceof List<?> list) || list.size() > 500) {
					throw ApiException.badRequest("invalid-setting", field + ": a list of up to 500 domains");
				}
				java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
				for (Object o : list) {
					String d = o == null ? "" : o.toString().trim().toLowerCase(java.util.Locale.ROOT);
					d = d.replaceFirst("^https?://", "").replaceFirst("^www\\.", "").replaceAll("/.*$", "");
					if (!d.matches("^[a-z0-9]([a-z0-9-]{0,62}\\.)+[a-z0-9-]{2,63}$")) {
						throw ApiException.badRequest("invalid-setting", "Not a domain: " + o);
					}
					out.add(d);
				}
				return List.copyOf(out);
			}
			case INTEGER_MAP -> {
				if (!(value instanceof java.util.Map<?, ?> map)) {
					throw ApiException.badRequest("invalid-setting", field + ": an object");
				}
				java.util.LinkedHashMap<String, Integer> out = new java.util.LinkedHashMap<>();
				for (String k : def.options()) {
					if (map.containsKey(k)) {
						out.put(k, integer(map.get(k), def));
					}
				}
				if (map.keySet().stream().anyMatch(k -> !def.options().contains(String.valueOf(k)))) {
					throw ApiException.badRequest("invalid-setting", field + ": keys " + def.options());
				}
				return out;
			}
			case EMAIL -> {
				String email = value == null ? "" : value.toString().trim();
				if (!email.isEmpty() && (email.length() > 254 || !email.matches("^[^\\s@<>\"?&]+@[^\\s@<>\"?&]+\\.[^\\s@<>\"?&]{2,}$"))) {
					throw ApiException.badRequest("invalid-setting", field + ": an email address or empty");
				}
				return email;
			}
			case TEXT_I18N -> {
				if (!(value instanceof java.util.Map<?, ?> map)) {
					throw ApiException.badRequest("invalid-setting", field + ": an object");
				}
				java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<>();
				for (String lang : com.hobbycenter.shared.i18n.I18n.LANGUAGES) {
					String text = map.get(lang) instanceof String s ? s.trim() : "";
					if (text.length() > def.max()) {
						throw ApiException.badRequest("invalid-setting", field + ": up to " + def.max() + " characters");
					}
					if (!text.isEmpty()) {
						out.put(lang, text);
					}
				}
				return out;
			}
			default -> {
				return value;
			}
		}
	}

	private static int integer(Object value, com.hobbycenter.shared.admin.SettingDefinitions.SettingDefinition def) {
		if (!(value instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) {
			throw ApiException.badRequest("invalid-setting", "value: a whole number");
		}
		int v = n.intValue();
		if ((def.min() != null && v < def.min()) || (def.max() != null && v > def.max())) {
			throw ApiException.badRequest("invalid-setting", "value: between " + def.min() + " and " + def.max());
		}
		return v;
	}

}
