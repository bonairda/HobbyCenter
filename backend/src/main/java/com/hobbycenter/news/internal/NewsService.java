package com.hobbycenter.news.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.news.internal.NewsDtos.FetchResultView;
import com.hobbycenter.news.internal.NewsDtos.NewsItemView;
import com.hobbycenter.news.internal.NewsDtos.NewsSourceRequest;
import com.hobbycenter.news.internal.NewsDtos.NewsSourceView;
import com.hobbycenter.news.internal.NewsDtos.NewsView;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Fuentes de noticias, importación con deduplicación y relación con items, y lectura
 * pública (ADR-048). La descarga se hace fuera de transacción; cada importación guarda
 * sus noticias en una transacción propia.
 */
@Service
class NewsService {

	static final String MODULE = "NEWS";

	private static final int IMAGES_PER_RUN = 10;

	private static final Logger log = LoggerFactory.getLogger(NewsService.class);

	/** Items relacionados como máximo por noticia. */
	private static final int MAX_ITEMS = 5;

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final FeedFetcher fetcher;

	private final NewsProperties props;

	private final HobbyCatalog hobbies;

	private final ItemCatalog items;

	private final Clock clock;

	NewsService(JdbcClient jdbc, TransactionTemplate tx, FeedFetcher fetcher, NewsProperties props,
			HobbyCatalog hobbies, ItemCatalog items, Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.fetcher = fetcher;
		this.props = props;
		this.hobbies = hobbies;
		this.items = items;
		this.clock = clock;
	}

	record Source(UUID id, String name, String type, String url, UUID hobbyId, String language, boolean active,
			int fetchIntervalMinutes, Instant lastFetchedAt, String lastError, String section) {

		static Source map(ResultSet rs, int n) throws SQLException {
			return new Source(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("type"),
					rs.getString("url"), rs.getObject("hobby_id", UUID.class), rs.getString("language"),
					rs.getBoolean("active"), rs.getInt("fetch_interval_minutes"), instant(rs, "last_fetched_at"),
					rs.getString("last_error"), rs.getString("section"));
		}

	}

	// --- Lectura pública ---------------------------------------------------------------------

	/**
	 * @param hobbySlug hobby con el módulo NEWS; null = todos los que lo tienen
	 * @param section solo las de esa sección del hobby: las de sus fuentes
	 * @param itemId solo las relacionadas con ese item
	 */
	PageResponse<NewsView> list(String hobbySlug, String section, UUID itemId, String language, int page, int size) {
		if (language != null && !language.isBlank() && !I18n.LANGUAGES.contains(language)) {
			throw ApiException.badRequest("validation", "language: one of " + I18n.LANGUAGES);
		}
		boolean byLanguage = language != null && !language.isBlank();
		boolean bySection = section != null && !section.isBlank();
		int p = Math.max(page, 0);
		int s = Math.clamp(size, 1, 50);
		List<HobbySummary> scope;
		if (hobbySlug != null && !hobbySlug.isBlank()) {
			HobbySummary h = hobbies.activeHobby(hobbySlug)
				.filter(x -> x.moduleEnabled(MODULE))
				.orElseThrow(() -> ApiException.notFound("Hobby"));
			scope = List.of(h);
		}
		else {
			scope = newsHobbies();
		}
		if (scope.isEmpty()) {
			return new PageResponse<>(List.of(), p, s, 0, 0);
		}
		Map<UUID, String> slugs = scope.stream().collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
		String where = """
				FROM news n JOIN news_sources s ON s.id = n.source_id
				WHERE n.hidden_at IS NULL AND n.hobby_id IN (:hobbies)
				""" + (itemId == null ? "" : " AND EXISTS (SELECT 1 FROM news_items ni WHERE ni.news_id = n.id AND ni.item_id = :item)")
				+ (byLanguage ? " AND n.language = :lang" : "") + (bySection ? " AND s.section = :section" : "");
		var count = jdbc.sql("SELECT count(*) " + where).param("hobbies", slugs.keySet());
		var select = jdbc.sql("""
				SELECT n.id, n.title, n.summary, n.url, n.image_url, n.hobby_id, n.language, n.published_at,
				       s.name AS source_name
				""" + where + " ORDER BY n.published_at DESC, n.id DESC LIMIT :limit OFFSET :offset")
			.param("hobbies", slugs.keySet())
			.param("limit", s)
			.param("offset", (long) p * s);
		if (itemId != null) {
			count = count.param("item", itemId);
			select = select.param("item", itemId);
		}
		if (byLanguage) {
			count = count.param("lang", language);
			select = select.param("lang", language);
		}
		if (bySection) {
			count = count.param("section", section);
			select = select.param("section", section);
		}
		long total = count.query(Long.class).single();
		List<Row> rows = select.query(Row::map).list();
		Map<UUID, List<NewsItemView>> related = related(rows.stream().map(Row::id).toList());
		List<NewsView> content = rows.stream()
			.map(r -> new NewsView(r.id(), r.title(), r.summary(), r.url(), r.imageUrl(), r.source(),
					slugs.getOrDefault(r.hobbyId(), ""), r.language(), r.publishedAt(),
					related.getOrDefault(r.id(), List.of())))
			.toList();
		return new PageResponse<>(content, p, s, total, (int) Math.ceil(total / (double) s));
	}

	/** Hobbies activos con el módulo NEWS. */
	List<HobbySummary> newsHobbies() {
		return hobbies.activeHobbies().stream().filter(h -> h.moduleEnabled(MODULE)).toList();
	}

	record Row(UUID id, String title, String summary, String url, String imageUrl, UUID hobbyId, String language,
			Instant publishedAt, String source) {

		static Row map(ResultSet rs, int n) throws SQLException {
			return new Row(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("summary"),
					rs.getString("url"), rs.getString("image_url"), rs.getObject("hobby_id", UUID.class),
					rs.getString("language"), instant(rs, "published_at"), rs.getString("source_name"));
		}

	}

	List<Row> latest(Collection<UUID> hobbyIds, String section, int limit) {
		Set<UUID> allowed = newsHobbies().stream().map(HobbySummary::id).collect(Collectors.toSet());
		List<UUID> ids = hobbyIds.stream().filter(allowed::contains).toList();
		if (ids.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("""
				SELECT n.id, n.title, n.summary, n.url, n.image_url, n.hobby_id, n.language, n.published_at,
				       s.name AS source_name
				FROM news n JOIN news_sources s ON s.id = n.source_id
				WHERE n.hidden_at IS NULL AND n.hobby_id IN (:hobbies)
				  AND (CAST(:section AS text) IS NULL OR s.section = :section)
				ORDER BY n.published_at DESC, n.id DESC LIMIT :limit
				""").param("hobbies", ids).param("section", section).param("limit", Math.clamp(limit, 1, 50)).query(Row::map).list();
	}

	/** Items publicados relacionados con cada noticia. */
	private Map<UUID, List<NewsItemView>> related(List<UUID> newsIds) {
		if (newsIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, List<UUID>> links = new LinkedHashMap<>();
		jdbc.sql("SELECT news_id, item_id FROM news_items WHERE news_id IN (:ids)")
			.param("ids", newsIds)
			.query((rs, n) -> Map.entry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list()
			.forEach(e -> links.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));
		Map<UUID, ItemSummary> found = items.find(links.values().stream().flatMap(List::stream).collect(Collectors.toSet()));
		Map<UUID, String> slugs = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
		Map<UUID, List<NewsItemView>> out = new HashMap<>();
		links.forEach((newsId, itemIds) -> out.put(newsId, itemIds.stream()
			.map(found::get)
			.filter(i -> i != null && i.published() && slugs.containsKey(i.hobbyId()))
			.map(i -> new NewsItemView(i.id(), title(i), slugs.get(i.hobbyId())))
			.toList()));
		return out;
	}

	private static String title(ItemSummary i) {
		String t = i.titleI18n() == null || i.titleI18n().isEmpty() ? null : I18n.resolve(i.titleI18n());
		return t == null || t.isBlank() ? i.title() : t;
	}

	void hide(UUID newsId) {
		int n = jdbc.sql("UPDATE news SET hidden_at = :now WHERE id = :id AND hidden_at IS NULL")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", newsId)
			.update();
		if (n == 0) {
			throw ApiException.notFound("News");
		}
	}

	// --- Fuentes (administración) ------------------------------------------------------------

	List<NewsSourceView> sources() {
		Map<UUID, String> slugs = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
		Map<UUID, Long> counts = jdbc.sql("SELECT source_id, count(*) FROM news GROUP BY source_id")
			.query((rs, n) -> Map.entry(rs.getObject(1, UUID.class), rs.getLong(2)))
			.list()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
		return jdbc.sql("SELECT * FROM news_sources ORDER BY name, id")
			.query(Source::map)
			.list()
			.stream()
			.map(s -> view(s, slugs, counts.getOrDefault(s.id(), 0L)))
			.toList();
	}

	private NewsSourceView source(UUID id) {
		return sources().stream()
			.filter(s -> s.id().equals(id))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("News source"));
	}

	private static NewsSourceView view(Source s, Map<UUID, String> slugs, long count) {
		return new NewsSourceView(s.id(), s.name(), s.type(), s.url(), slugs.getOrDefault(s.hobbyId(), ""),
				s.language(), s.active(), s.fetchIntervalMinutes(), s.lastFetchedAt(), s.lastError(), count,
				s.section());
	}

	NewsSourceView create(NewsSourceRequest r, UUID actor) {
		Valid v = validate(r);
		UUID id = Ids.newId();
		try {
			jdbc.sql("""
					INSERT INTO news_sources (id, name, url, hobby_id, language, active, fetch_interval_minutes,
					                          section, created_by, updated_by)
					VALUES (:id, :name, :url, :hobby, :lang, :active, :interval, :section, :actor, :actor)
					""")
				.param("id", id)
				.param("name", v.name())
				.param("url", v.url())
				.param("hobby", v.hobbyId())
				.param("lang", v.language())
				.param("active", r.active() == null || r.active())
				.param("interval", v.interval())
				.param("section", v.section())
				.param("actor", actor)
				.update();
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("source-exists", "This hobby already has a source with that URL");
		}
		return source(id);
	}

	NewsSourceView update(UUID id, NewsSourceRequest r, UUID actor) {
		Source current = find(id);
		Valid v = validate(r);
		try {
			jdbc.sql("""
					UPDATE news_sources SET name = :name, url = :url, hobby_id = :hobby, language = :lang,
					       active = :active, fetch_interval_minutes = :interval, section = :section, updated_at = now(),
					       updated_by = :actor, version = version + 1
					WHERE id = :id
					""")
				.param("id", id)
				.param("name", v.name())
				.param("url", v.url())
				.param("hobby", v.hobbyId())
				.param("lang", v.language())
				.param("active", r.active() == null ? current.active() : r.active())
				.param("interval", v.interval())
				.param("section", v.section())
				.param("actor", actor)
				.update();
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("source-exists", "This hobby already has a source with that URL");
		}
		return source(id);
	}

	/** Borra la fuente y sus noticias. */
	void delete(UUID id) {
		find(id);
		jdbc.sql("DELETE FROM news_sources WHERE id = :id").param("id", id).update();
	}

	private Source find(UUID id) {
		return jdbc.sql("SELECT * FROM news_sources WHERE id = :id")
			.param("id", id)
			.query(Source::map)
			.optional()
			.orElseThrow(() -> ApiException.notFound("News source"));
	}

	private record Valid(String name, String url, UUID hobbyId, String language, int interval, String section) {
	}

	private Valid validate(NewsSourceRequest r) {
		String name = r.name() == null ? "" : r.name().trim();
		if (name.isEmpty() || name.length() > 100) {
			throw ApiException.badRequest("validation", "name: 1-100 characters");
		}
		String url = FeedParser.httpUrl(r.url());
		if (url == null) {
			throw ApiException.badRequest("validation", "url: an absolute http(s) URL is required");
		}
		HobbySummary hobby = hobbies.activeHobby(r.hobby() == null ? "" : r.hobby())
			.orElseThrow(() -> ApiException.badRequest("validation", "hobby: unknown or inactive hobby"));
		String language = r.language() == null ? I18n.FALLBACK : r.language();
		if (!I18n.LANGUAGES.contains(language)) {
			throw ApiException.badRequest("validation", "language: one of " + I18n.LANGUAGES);
		}
		int interval = r.fetchIntervalMinutes() == null ? 60 : r.fetchIntervalMinutes();
		if (interval < 15 || interval > 1440) {
			throw ApiException.badRequest("validation", "fetchIntervalMinutes: 15-1440");
		}
		return new Valid(name, url, hobby.id(), language, interval, items.requireSection(hobby.id(), r.section()));
	}

	// --- Importación ------------------------------------------------------------------------

	FetchResultView fetchNow(UUID id) {
		return ingest(find(id));
	}

	/**
	 * @param sources fuentes leídas
	 * @param created noticias nuevas
	 * @param failed nombres de las que han fallado
	 */
	record FetchAll(int sources, int created, List<String> failed) {
	}

	/** Lee ya todas las fuentes activas (ADR-318), unas cuantas a la vez: una lenta no hace esperar a las demás. */
	FetchAll fetchAll() {
		Set<UUID> enabled = newsHobbies().stream().map(HobbySummary::id).collect(Collectors.toSet());
		List<Source> active = jdbc.sql("SELECT * FROM news_sources WHERE active ORDER BY name")
			.query(Source::map)
			.list()
			.stream()
			.filter(s -> enabled.contains(s.hobbyId()))
			.toList();
		int created = 0;
		List<String> failed = new ArrayList<>();
		try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
			var results = active.stream().map(s -> pool.submit(() -> ingest(s))).toList();
			for (int i = 0; i < results.size(); i++) {
				String name = active.get(i).name();
				try {
					FetchResultView r = results.get(i).get();
					created += r.created();
					if (r.error() != null) {
						failed.add(name);
					}
				}
				catch (java.util.concurrent.ExecutionException ex) {
					log.warn("News source {} failed", name, ex.getCause());
					failed.add(name);
				}
				catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					pool.shutdownNow();
					break;
				}
			}
		}
		return new FetchAll(active.size(), created, failed);
	}

	/** Importa las fuentes activas a las que les toca según su intervalo. */
	void fetchDue() {
		Instant now = clock.instant();
		List<Source> due = jdbc.sql("""
				SELECT * FROM news_sources
				WHERE active AND (last_fetched_at IS NULL
				      OR last_fetched_at + make_interval(mins => fetch_interval_minutes) <= :now)
				ORDER BY last_fetched_at NULLS FIRST
				""").param("now", Timestamp.from(now)).query(Source::map).list();
		Set<UUID> enabled = newsHobbies().stream().map(HobbySummary::id).collect(Collectors.toSet());
		for (Source s : due) {
			if (enabled.contains(s.hobbyId())) {
				FetchResultView r = ingest(s);
				if (r.error() != null) {
					log.info("News source {} failed: {}", s.name(), r.error());
				}
			}
		}
	}

	FetchResultView ingest(Source source) {
		List<FeedParser.FeedEntry> entries;
		record Validators(String etag, String lastModified) {
		}
		Validators v = jdbc.sql("SELECT etag, last_modified FROM news_sources WHERE id = :id")
			.param("id", source.id())
			.query((rs, n) -> new Validators(rs.getString(1), rs.getString(2)))
			.optional()
			.orElse(new Validators(null, null));
		try {
			FeedFetcher.Fetched fetched = fetcher.fetch(source.url(), v.etag(), v.lastModified());
			if (fetched.notModified()) {
				markFetched(source.id(), null);
				return new FetchResultView(0, 0, null);
			}
			entries = FeedParser.parse(fetched.body(), props.maxEntries());
			jdbc.sql("UPDATE news_sources SET etag = :e, last_modified = :m WHERE id = :id")
				.param("e", fetched.etag())
				.param("m", fetched.lastModified())
				.param("id", source.id())
				.update();
		}
		catch (FeedFetcher.FetchException | FeedParser.InvalidFeedException ex) {
			String error = ex.getMessage().length() > 500 ? ex.getMessage().substring(0, 500) : ex.getMessage();
			markFetched(source.id(), error);
			return new FetchResultView(0, 0, error);
		}
		Instant now = clock.instant();
		Integer created = tx.execute(status -> {
			int n = 0;
			for (FeedParser.FeedEntry e : entries) {
				if (insert(source, e, now)) {
					n++;
				}
			}
			return n;
		});
		markFetched(source.id(), null);
		return new FetchResultView(entries.size(), created == null ? 0 : created, null);
	}

	/** Inserta la noticia si no existe (misma entrada de la fuente o misma URL en el hobby). */
	private boolean insert(Source source, FeedParser.FeedEntry e, Instant now) {
		Instant published = e.publishedAt() == null || e.publishedAt().isAfter(now) ? now : e.publishedAt();
		UUID id = Ids.newId();
		List<UUID> inserted = jdbc.sql("""
				INSERT INTO news (id, source_id, external_id, title, summary, url, image_url, hobby_id, language,
				                  published_at)
				VALUES (:id, :source, :ext, :title, :summary, :url, :image, :hobby, :lang, :published)
				ON CONFLICT DO NOTHING
				RETURNING id
				""")
			.param("id", id)
			.param("source", source.id())
			.param("ext", e.externalId())
			.param("title", cut(e.title(), 300))
			.param("summary", cut(e.summary(), 500))
			.param("url", e.url())
			.param("image", e.imageUrl())
			.param("hobby", source.hobbyId())
			.param("lang", source.language())
			.param("published", Timestamp.from(published))
			.query(UUID.class)
			.list();
		if (inserted.isEmpty()) {
			return false;
		}
		// Items mencionados en el título o el resumen (los admins pueden añadir o quitar relaciones a mano)
		String text = e.title() + " " + (e.summary() == null ? "" : e.summary());
		for (UUID item : items.mentionedIn(source.hobbyId(), text, MAX_ITEMS)) {
			jdbc.sql("INSERT INTO news_items (news_id, item_id) VALUES (:n, :i) ON CONFLICT DO NOTHING")
				.param("n", id)
				.param("i", item)
				.update();
		}
		return true;
	}

	/**
	 * Las que llegan sin foto en el feed usan la de su artículo (ADR-363). Se mira una vez cada una, de pocas en
	 * pocas para no cargar la web de origen.
	 */
	void findImages() {
		record Pending(UUID id, String url) {
		}
		List<Pending> pending = jdbc.sql("""
				SELECT id, url FROM news
				WHERE image_url IS NULL AND image_checked_at IS NULL AND hidden_at IS NULL
				ORDER BY published_at DESC LIMIT :n
				""").param("n", IMAGES_PER_RUN).query((rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getString(2))).list();
		for (Pending p : pending) {
			String image = null;
			try {
				image = FeedParser.pageImage(fetcher.pageHead(p.url()), p.url());
			}
			catch (FeedFetcher.FetchException | IllegalArgumentException ex) {
				log.debug("No image for news {}: {}", p.id(), ex.getMessage());
			}
			jdbc.sql("UPDATE news SET image_url = :image, image_checked_at = :now WHERE id = :id")
				.param("image", image)
				.param("now", Timestamp.from(clock.instant()))
				.param("id", p.id())
				.update();
		}
	}

	/** Relación manual de una noticia con un item del mismo hobby (o quitarla). */
	void link(UUID newsId, UUID itemId, boolean linked) {
		UUID hobby = jdbc.sql("SELECT hobby_id FROM news WHERE id = :id").param("id", newsId).query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("News"));
		if (linked) {
			boolean sameHobby = items.find(itemId).map(i -> i.hobbyId().equals(hobby) && i.published()).orElse(false);
			if (!sameHobby) {
				throw ApiException.unprocessable("item-not-in-hobby", "The item must be published in the news hobby");
			}
			jdbc.sql("INSERT INTO news_items (news_id, item_id) VALUES (:n, :i) ON CONFLICT DO NOTHING")
				.param("n", newsId)
				.param("i", itemId)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM news_items WHERE news_id = :n AND item_id = :i").param("n", newsId).param("i", itemId).update();
		}
	}

	private void markFetched(UUID sourceId, String error) {
		jdbc.sql("UPDATE news_sources SET last_fetched_at = :now, last_error = :error WHERE id = :id")
			.param("now", Timestamp.from(clock.instant()))
			.param("error", error)
			.param("id", sourceId)
			.update();
	}

	/** Borra las noticias más antiguas que la retención configurada. */
	int purge() {
		return jdbc.sql("DELETE FROM news WHERE published_at < :limit")
			.param("limit", Timestamp.from(clock.instant().minus(props.retention())))
			.update();
	}

	private static String cut(String s, int max) {
		if (s == null || s.length() <= max) {
			return s;
		}
		return s.substring(0, max - 1).stripTrailing() + "…";
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp t = rs.getTimestamp(column);
		return t == null ? null : t.toInstant();
	}

}
