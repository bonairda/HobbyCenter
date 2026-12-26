package com.hobbycenter.collection.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog.ItemSummary;

/**
 * El calendario de una persona para el de su móvil (ADR-340): un enlace privado con sus apuntes y con los
 * lanzamientos que espera o desea, en iCalendar (RFC 5545). El enlace es lo único que hace falta para leerlo,
 * así que es largo, solo se enseña al crearlo y se cambia o se quita cuando se quiera.
 */
@Service
@Transactional
class CalendarFeedService {

	/** Lo pasado que se conserva. */
	private static final int PAST_DAYS = 60;

	private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

	private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

	private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

	private final SecureRandom random = new SecureRandom();

	private final JdbcClient jdbc;

	private final HobbyRules rules;

	private final ItemRefs refs;

	private final Clock clock;

	private final String web;

	CalendarFeedService(JdbcClient jdbc, HobbyRules rules, ItemRefs refs, Clock clock,
			@Value("${hobbycenter.identity.frontend-url}") String web) {
		this.jdbc = jdbc;
		this.rules = rules;
		this.refs = refs;
		this.clock = clock;
		this.web = web;
	}

	/** @param readAt última vez que lo leyó algún calendario */
	record Feed(Instant createdAt, Instant readAt) {
	}

	@Transactional(readOnly = true)
	Optional<Feed> of(UUID userId) {
		return jdbc.sql("SELECT created_at, read_at FROM calendar_feeds WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> new Feed(rs.getTimestamp(1).toInstant(),
					rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant()))
			.optional();
	}

	/** Crea el enlace; si ya había uno, deja de valer. */
	String create(UUID userId, Locale language) {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		jdbc.sql("""
				INSERT INTO calendar_feeds (user_id, token_hash, language, created_at) VALUES (:u, :h, :l, :now)
				ON CONFLICT (user_id) DO UPDATE SET token_hash = :h, language = :l, created_at = :now, read_at = NULL
				""")
			.param("u", userId)
			.param("h", hash(token))
			.param("l", "en".equals(language.getLanguage()) ? "en" : "es")
			.param("now", Timestamp.from(clock.instant()))
			.update();
		return token;
	}

	void delete(UUID userId) {
		jdbc.sql("DELETE FROM calendar_feeds WHERE user_id = :u").param("u", userId).update();
	}

	/** El calendario de ese enlace; vacío si no existe o se quitó. */
	Optional<String> read(String token) {
		record Owner(UUID userId, String language) {
		}
		return jdbc.sql("UPDATE calendar_feeds SET read_at = :now WHERE token_hash = :h RETURNING user_id, language")
			.param("now", Timestamp.from(clock.instant()))
			.param("h", hash(token))
			.query((rs, n) -> new Owner(rs.getObject(1, UUID.class), rs.getString(2)))
			.optional()
			.map(o -> write(o.userId(), "en".equals(o.language())));
	}

	private String write(UUID userId, boolean english) {
		LocalDate since = LocalDate.now(clock).minusDays(PAST_DAYS);
		StringBuilder out = new StringBuilder();
		line(out, "BEGIN:VCALENDAR");
		line(out, "VERSION:2.0");
		line(out, "PRODID:-//HobbyCenter//Calendar//ES");
		line(out, "CALSCALE:GREGORIAN");
		line(out, "X-WR-CALNAME:HobbyCenter");
		line(out, "REFRESH-INTERVAL;VALUE=DURATION:PT6H");
		line(out, "X-PUBLISHED-TTL:PT6H");
		notes(out, userId, since);
		releases(out, userId, since, english);
		line(out, "END:VCALENDAR");
		return out.toString();
	}

	private void notes(StringBuilder out, UUID userId, LocalDate since) {
		record Row(UUID id, UUID hobbyId, LocalDate day, LocalTime time, String title, String notes) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT id, hobby_id, day, at_time, title, notes FROM calendar_notes
				WHERE user_id = :u AND day >= :since ORDER BY day, at_time NULLS FIRST
				""")
			.param("u", userId)
			.param("since", Date.valueOf(since))
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
					rs.getObject(3, LocalDate.class), rs.getObject(4, LocalTime.class), rs.getString(5), rs.getString(6)))
			.list();
		for (Row r : rows) {
			Optional<HobbySummary> hobby = rules.activeHobby(r.hobbyId());
			if (hobby.isPresent()) {
				event(out, "note-" + r.id(), r.day(), r.time(), r.title(), r.notes(), "/h/" + hobby.get().slug() + "/releases");
			}
		}
	}

	/** Lo que tiene «Avísame» y lo que está en la lista de deseos, si tiene fecha. */
	private void releases(StringBuilder out, UUID userId, LocalDate since, boolean english) {
		Set<UUID> ids = new LinkedHashSet<>(jdbc.sql("""
				SELECT item_id FROM release_reminders WHERE user_id = :u
				UNION SELECT item_id FROM user_items WHERE user_id = :u AND in_wishlist AND deleted_at IS NULL
				""").param("u", userId).query(UUID.class).list());
		refs.summaries(ids)
			.values()
			.stream()
			.filter(i -> i.published() && i.releaseDate() != null && !i.releaseDate().isBefore(since))
			.filter(i -> rules.activeHobby(i.hobbyId()).isPresent())
			.sorted(java.util.Comparator.comparing(ItemSummary::releaseDate).thenComparing(ItemRefs::title))
			.forEach(i -> event(out, "release-" + i.id(), i.releaseDate(), null,
					(english ? "Out: " : "Sale: ") + title(i, english), null,
					"/h/" + refs.ref(i).hobby() + "/items/" + i.id()));
	}

	/** Quien lo lee es el calendario, sin idioma: vale el que tenía la persona al crear el enlace. */
	private static String title(ItemSummary item, boolean english) {
		String own = item.titleI18n() == null ? null : item.titleI18n().get(english ? "en" : "es");
		return own == null || own.isBlank() ? item.title() : own;
	}

	/** Con hora, la del reloj de quien lo mira: el apunte no guarda en qué país se escribió. */
	private void event(StringBuilder out, String uid, LocalDate day, LocalTime time, String title, String notes, String route) {
		line(out, "BEGIN:VEVENT");
		line(out, "UID:" + uid + "@hobbycenter");
		line(out, "DTSTAMP:" + UTC.format(clock.instant()));
		if (time == null) {
			line(out, "DTSTART;VALUE=DATE:" + DAY.format(day));
			line(out, "DTEND;VALUE=DATE:" + DAY.format(day.plusDays(1)));
			line(out, "TRANSP:TRANSPARENT");
		}
		else {
			line(out, "DTSTART:" + LOCAL.format(day.atTime(time)));
			line(out, "DURATION:PT1H");
		}
		line(out, "SUMMARY:" + escape(title));
		if (notes != null && !notes.isBlank()) {
			line(out, "DESCRIPTION:" + escape(notes));
		}
		line(out, "URL:" + web + route);
		line(out, "END:VEVENT");
	}

	static String escape(String text) {
		return text.replace("\\", "\\\\")
			.replace(";", "\\;")
			.replace(",", "\\,")
			.replace("\r\n", "\\n")
			.replace("\n", "\\n")
			.replaceAll("\\p{Cntrl}", " ");
	}

	/** Una línea de 75 bytes como mucho; lo que pasa sigue en otra que empieza por un espacio. */
	static void line(StringBuilder out, String text) {
		int bytes = 0;
		for (int i = 0; i < text.length();) {
			int c = text.codePointAt(i);
			int size = Character.toString(c).getBytes(StandardCharsets.UTF_8).length;
			if (bytes + size > 75) {
				out.append("\r\n ");
				bytes = 1;
			}
			out.appendCodePoint(c);
			bytes += size;
			i += Character.charCount(c);
		}
		out.append("\r\n");
	}

	private static String hash(String token) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
