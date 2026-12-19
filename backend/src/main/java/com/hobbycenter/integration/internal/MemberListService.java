package com.hobbycenter.integration.internal;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.integration.MemberLists;
import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;
import com.hobbycenter.shared.admin.SetupChecks;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.crypto.SecretCipher;
import com.hobbycenter.shared.web.ApiException;

/** Listas de otras webs por nombre de usuario (ADR-135): las lee y las relaciona con el catálogo. */
@Service
class MemberListService implements MemberLists, SetupChecks {

	private static final Logger log = LoggerFactory.getLogger(MemberListService.class);

	private static final int READS_PER_HOUR = 20;

	/** Tandas de {@link #MAX_IMPORT} por hora: hasta 4000 fichas. */
	private static final int IMPORTS_PER_HOUR = 200;

	/** Admite también la dirección del perfil pegada entera. */
	private static final Pattern PROFILE_URL = Pattern.compile("^(?:https?://)?(?:www\\.|app\\.)?"
			+ "(?:anilist\\.co/user|myanimelist\\.net/(?:profile|animelist|mangalist)|letterboxd\\.com|trakt\\.tv/users)"
			+ "/([^/?#]+).*$", Pattern.CASE_INSENSITIVE);

	private static final Pattern USERNAME = Pattern.compile("[\\p{L}\\p{N}_.-]{1,60}");

	private final Map<String, MemberListReader> readers;

	private final Map<String, CatalogConnector> connectors;

	private final IntegrationRepository integrations;

	private final IntegrationService service;

	private final ImportEngine engine;

	private final HobbyCatalog catalog;

	private final JdbcClient jdbc;

	private final SecretCipher cipher;

	private final RateLimiter limiter;

	private final Clock clock;

	MemberListService(List<MemberListReader> readers, List<CatalogConnector> connectors,
			IntegrationRepository integrations, IntegrationService service, ImportEngine engine, HobbyCatalog catalog,
			JdbcClient jdbc, SecretCipher cipher, RateLimiter limiter, Clock clock) {
		this.readers = new TreeMap<>(readers.stream().collect(Collectors.toMap(MemberListReader::code, r -> r)));
		this.connectors = connectors.stream().collect(Collectors.toMap(CatalogConnector::code, c -> c));
		this.integrations = integrations;
		this.service = service;
		this.engine = engine;
		this.catalog = catalog;
		this.jdbc = jdbc;
		this.cipher = cipher;
		this.limiter = limiter;
		this.clock = clock;
	}

	@Override
	public List<ListSource> sources(UUID hobbyId) {
		Set<String> keys = withKey();
		return readers.values()
			.stream()
			.filter(r -> !r.needsKey() || keys.contains(r.code()))
			.filter(r -> integration(r).filter(i -> hobbyId.equals(i.getHobbyId())).isPresent())
			.map(r -> new ListSource(r.code(), r.name()))
			.toList();
	}

	@Override
	public List<ListEntry> read(String source, UUID hobbyId, String username, UUID userId) {
		MemberListReader reader = reader(source);
		Integration integration = integration(reader).filter(i -> hobbyId.equals(i.getHobbyId()))
			.orElseThrow(MemberListService::disabled);
		String key = reader.needsKey() ? key(reader.code()).orElseThrow(MemberListService::disabled) : null;
		String name = username(username);
		limit("member-list|" + userId, READS_PER_HOUR);
		List<MemberListReader.Entry> entries;
		try {
			entries = reader.read(name, key);
		}
		catch (MemberListReader.ListNotFound ex) {
			throw notFound();
		}
		catch (ConnectorException ex) {
			throw unavailable(reader, ex);
		}
		return relate(reader, integration, entries);
	}

	@Override
	public Optional<List<ListEntry>> fromMyAnimeListExport(UUID hobbyId, List<ExportEntry> entries) {
		MemberListReader reader = readers.get(MYANIMELIST);
		Optional<Integration> integration = reader == null ? Optional.empty()
				: integration(reader).filter(i -> hobbyId.equals(i.getHobbyId()) && i.isActive());
		if (integration.isEmpty() || !(connectors.get(reader.catalog()) instanceof AniListConnector anilist)) {
			return Optional.empty();
		}
		Map<String, String> anime;
		Map<String, String> manga;
		try {
			anime = anilist.byMyAnimeListIds(malIds(entries, false), false);
			manga = anilist.byMyAnimeListIds(malIds(entries, true), true);
		}
		catch (ConnectorException ex) {
			throw unavailable(reader, ex);
		}
		List<MemberListReader.Entry> found = entries.stream()
			.map(e -> new MemberListReader.Entry(e.manga(), (e.manga() ? manga : anime).get(e.malId()), e.title(),
					e.status(), e.rating(), e.progress(), e.startedAt(), e.finishedAt(), e.notes()))
			.toList();
		return Optional.of(relate(reader, integration.get(), found));
	}

	private static List<String> malIds(List<ExportEntry> entries, boolean manga) {
		return entries.stream()
			.filter(e -> e.manga() == manga && e.malId() != null && e.malId().matches("\\d{1,9}"))
			.map(ExportEntry::malId)
			.distinct()
			.toList();
	}

	/** Cada obra con su item del catálogo si ya está, o con su número en la fuente si se puede traer. */
	private List<ListEntry> relate(MemberListReader reader, Integration integration,
			List<MemberListReader.Entry> entries) {
		Map<String, UUID> known = engine.importedItems(integration,
				entries.stream()
					.map(MemberListReader.Entry::externalId)
					.filter(Objects::nonNull)
					.collect(Collectors.toSet()));
		boolean canImport = service.usable(integration);
		String first = catalog.contentType(integration.getTargetContentTypeId()).map(ContentTypeSummary::code).orElse("");
		String second = Objects.toString(integration.getMapping()
			.get(reader.catalog().equals(AniListConnector.CODE) ? "mangaType" : "seriesType"), "");
		List<ListEntry> out = new ArrayList<>();
		for (MemberListReader.Entry e : entries) {
			UUID itemId = e.externalId() == null ? null : known.get(e.externalId());
			// Hay listas con las fechas al revés: la de inicio se ignora
			boolean backwards = e.startedAt() != null && e.finishedAt() != null && e.finishedAt().isBefore(e.startedAt());
			out.add(new ListEntry(e.second() ? second : first, itemId, itemId == null && canImport ? e.externalId() : null,
					e.title(), e.status(), e.rating(), e.progress(), backwards ? null : e.startedAt(), e.finishedAt(), e.notes()));
		}
		return out;
	}

	@Override
	public Map<String, UUID> importMissing(String source, Collection<String> externalIds, UUID userId) {
		Set<String> ids = new LinkedHashSet<>(externalIds);
		if (ids.isEmpty()) {
			return Map.of();
		}
		if (ids.size() > MAX_IMPORT) {
			throw ApiException.badRequest("validation", "At most " + MAX_IMPORT + " new items at once");
		}
		MemberListReader reader = reader(source);
		Integration integration = integration(reader).filter(service::usable).orElseThrow(MemberListService::disabled);
		CatalogConnector connector = connectors.get(reader.catalog());
		limit("member-list-import|" + userId, IMPORTS_PER_HOUR);
		Map<String, UUID> out = new HashMap<>(engine.importedItems(integration, ids));
		List<String> missing = ids.stream().filter(id -> !out.containsKey(id)).toList();
		if (!missing.isEmpty()) {
			try {
				out.putAll(engine.importRecords(integration, connector,
						connector.fetch(service.credentials(integration), integration.getMapping(), missing), false, false,
						userId, new ImportEngine.Stats()));
			}
			catch (ConnectorException ex) {
				throw unavailable(reader, ex);
			}
		}
		return out;
	}

	// --- Claves -------------------------------------------------------------------------------

	record KeyState(String code, String name, boolean hasKey) {
	}

	/** Webs que piden una clave, y si está puesta (la clave no sale nunca). */
	List<KeyState> keys() {
		Set<String> keys = withKey();
		return readers.values()
			.stream()
			.filter(MemberListReader::needsKey)
			.map(r -> new KeyState(r.code(), r.name(), keys.contains(r.code())))
			.toList();
	}

	/** Guarda la clave tras probarla con la web; vacía, la quita. */
	void saveKey(String source, String key, UUID adminId) {
		MemberListReader reader = readers.get(source);
		if (reader == null || !reader.needsKey()) {
			throw ApiException.notFound("Source");
		}
		String clean = key == null ? "" : key.strip();
		if (clean.length() > 200 || !clean.chars().allMatch(c -> c > 32 && c < 127)) {
			throw ApiException.unprocessable("list-source-key-invalid", "Invalid key");
		}
		if (!clean.isEmpty()) {
			try {
				reader.testKey(clean);
			}
			catch (ConnectorException ex) {
				if (ex.status() >= 400 && ex.status() < 429) {
					throw ApiException.unprocessable("list-source-key-invalid", reader.name() + " rejected the key");
				}
				throw unavailable(reader, ex);
			}
		}
		jdbc.sql("""
				INSERT INTO member_list_keys (source, api_key, updated_at, updated_by) VALUES (:s, :k, :now, :u)
				ON CONFLICT (source) DO UPDATE SET api_key = EXCLUDED.api_key, updated_at = EXCLUDED.updated_at,
				                                   updated_by = EXCLUDED.updated_by
				""")
			.param("s", source)
			.param("k", clean.isEmpty() ? null : cipher.encrypt(clean), Types.BINARY)
			.param("now", Timestamp.from(clock.instant()))
			.param("u", adminId)
			.update();
	}

	@Override
	public List<SetupCheck> setupChecks() {
		return List.of(new SetupCheck("memberLists", Level.OPTIONAL, keys().stream().allMatch(KeyState::hasKey),
				"/admin/integrations", "integration.manage", 65));
	}

	private Set<String> withKey() {
		return Set.copyOf(jdbc.sql("SELECT source FROM member_list_keys WHERE api_key IS NOT NULL").query(String.class).list());
	}

	private Optional<String> key(String source) {
		return jdbc.sql("SELECT api_key FROM member_list_keys WHERE source = :s AND api_key IS NOT NULL")
			.param("s", source)
			.query((rs, n) -> cipher.decrypt(rs.getBytes(1)))
			.optional();
	}

	// --- Internos -----------------------------------------------------------------------------

	static String username(String value) {
		String v = value == null ? "" : value.strip();
		Matcher url = PROFILE_URL.matcher(v);
		if (url.matches()) {
			v = url.group(1);
		}
		v = v.startsWith("@") ? v.substring(1) : v;
		if (!USERNAME.matcher(v).matches() || v.matches("\\.+")) {
			throw notFound();
		}
		return v;
	}

	private MemberListReader reader(String source) {
		MemberListReader reader = source == null ? null : readers.get(source);
		if (reader == null) {
			throw disabled();
		}
		return reader;
	}

	private Optional<Integration> integration(MemberListReader reader) {
		return integrations.findByCode(reader.catalog());
	}

	private void limit(String key, int perHour) {
		if (!limiter.tryAcquire(key, perHour, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "list-rate-limited", "Too many requests, try again later");
		}
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "list-user-not-found", "User not found or private list");
	}

	private static ApiException disabled() {
		return ApiException.unprocessable("list-source-disabled", "Source not available");
	}

	private static ApiException unavailable(MemberListReader reader, ConnectorException ex) {
		log.warn("{} list could not be read: {}", reader.name(), ex.getMessage());
		return new ApiException(HttpStatus.BAD_GATEWAY, "list-source-unavailable", reader.name() + " did not answer");
	}

}
