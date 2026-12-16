package com.hobbycenter.moderation.internal;

import java.net.IDN;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Antispam y moderación preventiva (ADR-084). Los parámetros son ajustes del sistema
 * ({@code moderation.*}, editables en /admin/settings).
 */
@Service
class ContentGuardService implements ContentGuard {

	/** Quien hace los reportes automáticos. */
	static final UUID SYSTEM = new UUID(0L, 0L);

	static final String ENABLED = "moderation.guard_enabled";

	static final String NEW_ACCOUNT_DAYS = "moderation.new_account_days";

	static final String FIRST_REVIEWS = "moderation.first_contributions_review";

	static final String BLOCKED = "moderation.blocked_domains";

	static final String SUSPICIOUS = "moderation.suspicious_domains";

	static final String HOURLY_LIMITS = "moderation.new_account_hourly_limits";

	/** Enlaces como mucho en un texto de una cuenta nueva. */
	static final int NEW_ACCOUNT_MAX_LINKS = 3;

	private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?://|www\\.)[^\\s<>\"')\\]]+");

	private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");

	private static final Map<String, Integer> DEFAULT_LIMITS = Map.of("POST", 10, "COMMENT", 20, "REVIEW", 10,
			"LISTING", 5, "REPLY", 20, "MESSAGE", 30, "LIST", 10, "SUPPORT", 10);

	private final SystemSettings settings;

	private final UserDirectory users;

	private final RateLimiter limiter;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final String ownHost;

	ContentGuardService(SystemSettings settings, UserDirectory users, RateLimiter limiter, JdbcClient jdbc, Clock clock,
			@Value("${hobbycenter.notification.frontend-url:http://localhost:4200}") String frontendUrl) {
		this.settings = settings;
		this.users = users;
		this.limiter = limiter;
		this.jdbc = jdbc;
		this.clock = clock;
		this.ownHost = host(frontendUrl);
	}

	@Override
	public void check(UUID authorId, Kind kind, String text) {
		if (exempt()) {
			return;
		}
		List<String> hosts = hosts(text);
		Set<String> blocked = domains(BLOCKED);
		for (String h : hosts) {
			if (matches(h, blocked)) {
				throw ApiException.unprocessable("content-blocked", "Links to " + h + " are not allowed");
			}
		}
		if (!isNew(authorId)) {
			return;
		}
		if (hosts.size() > NEW_ACCOUNT_MAX_LINKS) {
			throw ApiException.unprocessable("too-many-links",
					"New accounts can add up to " + NEW_ACCOUNT_MAX_LINKS + " links");
		}
		int limit = hourlyLimit(kind);
		if (!limiter.tryAcquire("guard|" + kind + "|" + authorId, limit, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "new-account-limit",
					"New accounts can publish up to " + limit + " of these per hour", Map.of("limit", limit));
		}
	}

	@Override
	public void published(UUID authorId, Kind kind, UUID contentId, String text) {
		if (!kind.reviewable() || exempt()) {
			return;
		}
		boolean isNew = isNew(authorId);
		List<String> hosts = hosts(text);
		Set<String> suspicious = domains(SUSPICIOUS);
		List<String> reasons = new ArrayList<>();
		String reason = "OTHER";
		List<String> odd = hosts.stream().filter(h -> suspicious(h, suspicious)).distinct().toList();
		if (!odd.isEmpty()) {
			reasons.add("Enlace sospechoso: " + String.join(", ", odd));
			reason = "SPAM";
		}
		if (isNew && !hosts.isEmpty() && odd.isEmpty()) {
			reasons.add("Enlaces de una cuenta nueva: " + String.join(", ", new LinkedHashSet<>(hosts)));
			reason = "SPAM";
		}
		if (isNew) {
			int number = contributions(authorId);
			int firstReviews = intSetting(FIRST_REVIEWS, 3);
			if (number <= firstReviews) {
				reasons.add("Aportación " + number + " de " + firstReviews + " de una cuenta nueva");
			}
		}
		if (reasons.isEmpty()) {
			return;
		}
		jdbc.sql("""
				INSERT INTO reports (id, reporter_id, target_type, target_id, reason, details, automatic, created_by, updated_by)
				VALUES (:id, :system, :type, :target, :reason, :details, true, :system, :system)
				ON CONFLICT DO NOTHING
				""")
			.param("id", Ids.newId())
			.param("system", SYSTEM)
			.param("type", kind.name())
			.param("target", contentId)
			.param("reason", reason)
			.param("details", "Revisión preventiva · " + String.join(" · ", reasons))
			.update();
	}

	// --- Reglas -------------------------------------------------------------------------------

	private boolean exempt() {
		return !settings.getBoolean(ENABLED, true) || CurrentUser.hasAuthority("moderation.report.manage");
	}

	/** Cuenta creada hace menos de {@code moderation.new_account_days} días. */
	boolean isNew(UUID userId) {
		int days = intSetting(NEW_ACCOUNT_DAYS, 7);
		if (days <= 0) {
			return false;
		}
		return users.memberSince(userId)
			.map(since -> since.isAfter(clock.instant().minus(Duration.ofDays(days))))
			.orElse(false);
	}

	/** Suma una aportación pública y devuelve cuántas lleva. */
	private int contributions(UUID userId) {
		return jdbc.sql("""
				INSERT INTO moderation_contributions (user_id, count, last_at) VALUES (:u, 1, :now)
				ON CONFLICT (user_id) DO UPDATE SET count = moderation_contributions.count + 1, last_at = EXCLUDED.last_at
				RETURNING count
				""")
			.param("u", userId)
			.param("now", Timestamp.from(clock.instant()))
			.query(Integer.class)
			.single();
	}

	private int hourlyLimit(Kind kind) {
		Object value = settings.get(HOURLY_LIMITS).orElse(null);
		if (value instanceof Map<?, ?> map && map.get(kind.name()) instanceof Number n) {
			return Math.max(1, n.intValue());
		}
		return DEFAULT_LIMITS.getOrDefault(kind.name(), 20);
	}

	private int intSetting(String key, int fallback) {
		return settings.get(key).filter(Number.class::isInstance).map(v -> ((Number) v).intValue()).orElse(fallback);
	}

	private Set<String> domains(String key) {
		Object value = settings.get(key).orElse(null);
		Set<String> out = new LinkedHashSet<>();
		if (value instanceof List<?> list) {
			list.stream()
				.filter(String.class::isInstance)
				.map(v -> ((String) v).trim().toLowerCase(Locale.ROOT))
				.filter(v -> !v.isEmpty())
				.forEach(out::add);
		}
		return out;
	}

	/** El dominio o uno de sus subdominios. */
	static boolean matches(String host, Set<String> domains) {
		for (String d : domains) {
			if (host.equals(d) || host.endsWith("." + d)) {
				return true;
			}
		}
		return false;
	}

	/** Acortadores y dominios de la lista, IPs en lugar de nombre y dominios con caracteres raros. */
	static boolean suspicious(String host, Set<String> suspicious) {
		return matches(host, suspicious) || IPV4.matcher(host).matches() || host.startsWith("[")
				|| host.contains("xn--");
	}

	/** Dominios enlazados en el texto (sin los de la propia aplicación). */
	List<String> hosts(String text) {
		List<String> out = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return out;
		}
		Matcher m = URL.matcher(text);
		while (m.find()) {
			String raw = m.group();
			String h = host(raw.toLowerCase(Locale.ROOT).startsWith("www.") ? "http://" + raw : raw);
			if (h != null && !h.equals(ownHost)) {
				out.add(h);
			}
		}
		return out;
	}

	/** Dominio de una URL (también con caracteres no ASCII, que se pasan a punycode). */
	static String host(String url) {
		int start = url.indexOf("://");
		String rest = start < 0 ? url : url.substring(start + 3);
		String authority = rest.split("[/?#]", 2)[0];
		authority = authority.substring(authority.lastIndexOf('@') + 1);
		String h = authority.startsWith("[") ? authority.substring(0, authority.indexOf(']') + 1)
				: authority.split(":", 2)[0];
		h = h.toLowerCase(Locale.ROOT).replaceAll("\\.+$", "");
		if (h.startsWith("www.")) {
			h = h.substring(4);
		}
		try {
			h = IDN.toASCII(h);
		}
		catch (IllegalArgumentException ignored) {
			// se queda como está
		}
		return h.isEmpty() ? null : h;
	}

}
