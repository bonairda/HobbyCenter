package com.hobbycenter.configuration.internal;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.WidgetCatalog;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;

/**
 * Widgets y temas de dashboard: lectura cacheada para otros módulos y edición desde
 * admin. Las definiciones de widget las crea cada migración (el código que pinta el
 * widget tiene que existir); admin solo cambia nombre, tamaños, feature y si está activo.
 */
@Service
@Transactional
class WidgetCatalogService implements WidgetCatalog {

	private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{1,49}");

	private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

	private final JdbcClient jdbc;

	private final ConfigCache cache;

	/** El propio servicio a través de su proxy, para que buscar un widget o un tema use la caché. */
	private final WidgetCatalog self;

	WidgetCatalogService(JdbcClient jdbc, ConfigCache cache,
			@org.springframework.context.annotation.Lazy WidgetCatalog self) {
		this.self = self;
		this.jdbc = jdbc;
		this.cache = cache;
	}

	@Override
	@Transactional(readOnly = true)
	public List<WidgetDefinition> widgets() {
		return cache.get(ConfigCache.WIDGETS, org.springframework.cache.interceptor.SimpleKey.EMPTY, () -> {
			return jdbc.sql("""
					SELECT code, name_i18n::text AS name, module_code, required_feature, config_schema::text AS schema,
					       default_w, default_h, min_w, min_h, active
					FROM widget_definitions ORDER BY code
					""")
				.query((rs, n) -> new WidgetDefinition(rs.getString("code"), Json.toStringMap(rs.getString("name")),
						rs.getString("module_code"), rs.getString("required_feature"), toMap(rs.getString("schema")),
						rs.getInt("default_w"), rs.getInt("default_h"), rs.getInt("min_w"), rs.getInt("min_h"),
						rs.getBoolean("active")))
				.list();
		});
	}

	@Override
	public java.util.Optional<WidgetDefinition> widget(String code) {
		return self.widgets().stream().filter(w -> w.code().equals(code)).findFirst();
	}

	@Override
	public java.util.Optional<Theme> theme(String code) {
		return self.themes().stream().filter(t -> t.code().equals(code)).findFirst();
	}

	@Override
	@Transactional(readOnly = true)
	public List<Theme> themes() {
		return cache.get(ConfigCache.THEMES, org.springframework.cache.interceptor.SimpleKey.EMPTY, () -> {
			return jdbc.sql("""
					SELECT code, name_i18n::text AS name, tokens::text AS tokens, required_feature, active
					FROM themes ORDER BY CASE WHEN code = 'DEFAULT' THEN 0 ELSE 1 END, code
					""")
				.query((rs, n) -> new Theme(rs.getString("code"), Json.toStringMap(rs.getString("name")),
						toMap(rs.getString("tokens")), rs.getString("required_feature"), rs.getBoolean("active")))
				.list();
		});
	}

	/** Cambios de admin en una definición de widget. */
	record WidgetData(Map<String, String> name, String requiredFeature, int defaultW, int defaultH, int minW, int minH,
			boolean active) {
	}

	WidgetDefinition updateWidget(String code, WidgetData d) {
		check(d.minW() >= 1 && d.minW() <= d.defaultW() && d.defaultW() <= 12, "w: 1 <= minW <= defaultW <= 12");
		check(d.minH() >= 1 && d.minH() <= d.defaultH() && d.defaultH() <= 6, "h: 1 <= minH <= defaultH <= 6");
		int updated = jdbc.sql("""
				UPDATE widget_definitions SET name_i18n = :name::jsonb, required_feature = :feature,
				       default_w = :dw, default_h = :dh, min_w = :mw, min_h = :mh, active = :active
				WHERE code = :code
				""")
			.param("name", Json.write(d.name()))
			.param("feature", blankToNull(d.requiredFeature()))
			.param("dw", d.defaultW())
			.param("dh", d.defaultH())
			.param("mw", d.minW())
			.param("mh", d.minH())
			.param("active", d.active())
			.param("code", code)
			.update();
		if (updated == 0) {
			throw ApiException.notFound("Widget");
		}
		cache.evict();
		return widget(code).orElseThrow(); // llamada interna: sin caché
	}

	record ThemeData(Map<String, String> name, Map<String, Object> tokens, String requiredFeature, boolean active) {
	}

	Theme createTheme(String code, ThemeData d) {
		check(code != null && CODE.matcher(code).matches(), "code: A-Z, 0-9 and _ (2-50)");
		validateTokens(d.tokens());
		boolean exists = jdbc.sql("SELECT count(*) > 0 FROM themes WHERE code = :c").param("c", code).query(Boolean.class).single();
		if (exists) {
			throw ApiException.conflict("duplicate-code", "A theme with that code already exists");
		}
		jdbc.sql("""
				INSERT INTO themes (id, code, name_i18n, tokens, required_feature, active)
				VALUES (:id, :code, :name::jsonb, :tokens::jsonb, :feature, :active)
				""")
			.param("id", UUID.randomUUID())
			.param("code", code)
			.param("name", Json.write(d.name()))
			.param("tokens", Json.write(d.tokens() == null ? Map.of() : d.tokens()))
			.param("feature", blankToNull(d.requiredFeature()))
			.param("active", d.active())
			.update();
		cache.evict();
		return theme(code).orElseThrow(); // llamada interna: sin caché
	}

	Theme updateTheme(String code, ThemeData d) {
		validateTokens(d.tokens());
		int updated = jdbc.sql("""
				UPDATE themes SET name_i18n = :name::jsonb, tokens = :tokens::jsonb, required_feature = :feature,
				       active = :active
				WHERE code = :code
				""")
			.param("name", Json.write(d.name()))
			.param("tokens", Json.write(d.tokens() == null ? Map.of() : d.tokens()))
			.param("feature", blankToNull(d.requiredFeature()))
			.param("active", d.active())
			.param("code", code)
			.update();
		if (updated == 0) {
			throw ApiException.notFound("Theme");
		}
		cache.evict();
		return theme(code).orElseThrow(); // llamada interna: sin caché
	}


	/** Tokens de tema admitidos (acaban en CSS, así que solo valores cerrados). */
	static final java.util.Set<String> COLOR_TOKENS = java.util.Set.of("accent", "surface", "surfaceDark");

	/**
	 * {@code accent}, {@code surface} (fondo de los widgets en tema claro) y {@code surfaceDark}
	 * (en oscuro): colores #rrggbb; {@code radius}: esquinas de 0 a 28 px; {@code header}:
	 * {@code border} (línea de color) o {@code filled} (cabecera de color).
	 */
	private static void validateTokens(Map<String, Object> tokens) {
		if (tokens == null) {
			return;
		}
		tokens.forEach((key, value) -> {
			if (COLOR_TOKENS.contains(key)) {
				check(value instanceof String s && COLOR.matcher(s).matches(), "tokens." + key + ": colour #rrggbb");
			}
			else if (key.equals("radius")) {
				check(value instanceof Number n && n.intValue() >= 0 && n.intValue() <= 28 && n.doubleValue() == n.intValue(),
						"tokens.radius: 0-28");
			}
			else if (key.equals("header")) {
				check("border".equals(value) || "filled".equals(value), "tokens.header: border or filled");
			}
			else {
				check(false, "tokens." + key + ": unknown token (accent, surface, surfaceDark, radius, header)");
			}
		});
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw ApiException.badRequest("validation", message);
		}
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	private static Map<String, Object> toMap(String json) {
		return json == null ? Map.of() : Json.MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {
		});
	}

}
