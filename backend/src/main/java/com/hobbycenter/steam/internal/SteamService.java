package com.hobbycenter.steam.internal;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.crypto.SecretCipher;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;
import com.hobbycenter.steam.internal.SteamDtos.SteamAccountView;
import com.hobbycenter.steam.internal.SteamDtos.SteamAchievementView;
import com.hobbycenter.steam.internal.SteamDtos.SteamAddResultView;
import com.hobbycenter.steam.internal.SteamDtos.SteamDayView;
import com.hobbycenter.steam.internal.SteamDtos.SteamGameView;
import com.hobbycenter.steam.internal.SteamDtos.SteamStatsView;
import com.hobbycenter.steam.internal.SteamDtos.SteamStatusCountView;
import com.hobbycenter.steam.internal.SteamStore.Account;
import com.hobbycenter.steam.internal.SteamStore.Game;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cuenta de Steam de una persona (ADR-133): vincularla, ver sus juegos y logros y apuntar el
 * estado de cada uno en su seguimiento.
 *
 * <p>
 * Se vincula en dos pasos. Steam confirma quién es (OpenID 2.0) y el navegador vuelve con un código
 * cifrado que lleva su número de Steam y la cuenta que lo pidió; la cuenta solo se vincula cuando esa
 * misma persona, con su sesión, entrega el código. Así nadie puede hacer que otro vincule su Steam a
 * una cuenta ajena pasándole un enlace, y sirve igual desde la app, donde Steam se abre en el navegador.
 */
@Service
class SteamService {

	private static final Duration LINK_TTL = Duration.ofMinutes(15);

	private static final Duration CODE_TTL = Duration.ofMinutes(10);

	private static final Pattern CLAIMED_ID = Pattern.compile("https?://steamcommunity\\.com/openid/id/(\\d{17})");

	/** Lo que Steam tiene que haber firmado para fiarse de la respuesta. */
	private static final Set<String> SIGNED = Set.of("op_endpoint", "claimed_id", "identity", "return_to",
			"response_nonce");

	/** Juegos que se añaden de una vez. */
	private static final int MAX_ADD = 5000;

	private static final int HISTORY_DAYS = 30;

	private static final String HOBBY = "gaming";

	private final SteamStore store;

	private final SteamClient steam;

	private final SteamSync sync;

	private final SecretCipher cipher;

	private final SteamProperties props;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final CollectionInsights insights;

	private final CollectionTransfers collection;

	private final RateLimiter limiter;

	private final JsonMapper json;

	private final Clock clock;

	SteamService(SteamStore store, SteamClient steam, SteamSync sync, SecretCipher cipher, SteamProperties props,
			ItemCatalog items, HobbyCatalog hobbies, CollectionInsights insights, CollectionTransfers collection,
			RateLimiter limiter, JsonMapper json, Clock clock) {
		this.store = store;
		this.steam = steam;
		this.sync = sync;
		this.cipher = cipher;
		this.props = props;
		this.items = items;
		this.hobbies = hobbies;
		this.insights = insights;
		this.collection = collection;
		this.limiter = limiter;
		this.json = json;
		this.clock = clock;
	}

	// --- Vincular -------------------------------------------------------------------------------

	/** Dirección de Steam en la que la persona confirma su cuenta. @param app se abre desde la app móvil */
	String linkUrl(UUID userId, boolean app) {
		requireEnabled();
		String select = enc("http://specs.openid.net/auth/2.0/identifier_select");
		return props.openidUrl() + "?openid.ns=" + enc("http://specs.openid.net/auth/2.0")
				+ "&openid.mode=checkid_setup&openid.return_to=" + enc(returnTo(token("link", userId, null, app, LINK_TTL)))
				+ "&openid.realm=" + enc(props.frontendUrl()) + "&openid.identity=" + select + "&openid.claimed_id=" + select;
	}

	/** Vuelta de Steam: a qué página va el navegador, con el código o con el error. */
	String callback(String state, Map<String, String> openid) {
		JsonNode link = read("link", state);
		boolean app = link != null && link.path("app").asBoolean(false);
		String page = props.frontendUrl() + (app ? "/auth/app-callback" : "/steam");
		if (link == null) {
			return page + "?steamError=steam-link-expired";
		}
		if (!"id_res".equals(openid.get("openid.mode"))) {
			return page + "?steamError=steam-cancelled";
		}
		Matcher id = CLAIMED_ID.matcher(openid.getOrDefault("openid.claimed_id", ""));
		boolean valid = id.matches() && openid.get("openid.claimed_id").equals(openid.get("openid.identity"))
				&& props.openidUrl().equals(openid.get("openid.op_endpoint"))
				&& returnTo(state).equals(openid.get("openid.return_to"))
				&& new HashSet<>(Arrays.asList(openid.getOrDefault("openid.signed", "").split(","))).containsAll(SIGNED);
		try {
			if (!valid || !steam.confirms(openid)) {
				return page + "?steamError=steam-link-failed";
			}
		}
		catch (SteamException ex) {
			return page + "?steamError=" + ex.code();
		}
		UUID user = UUID.fromString(link.path("u").asString());
		return page + "?steamCode=" + enc(token("confirm", user, id.group(1), app, CODE_TTL));
	}

	/** Último paso: la persona que lo pidió, con su sesión, entrega el código. */
	SteamAccountView confirm(UUID userId, String code) {
		byte[] key = requireEnabled();
		JsonNode data = read("confirm", code);
		if (data == null || !userId.toString().equals(data.path("u").asString(""))) {
			throw ApiException.badRequest("steam-link-expired", "Invalid or expired code");
		}
		String steamId = data.path("s").asString();
		Optional<Account> current = store.account(userId);
		if (current.isPresent()) {
			if (current.get().steamId().equals(steamId)) {
				return view(userId);
			}
			throw ApiException.conflict("steam-already-linked", "Another Steam account is linked");
		}
		if (store.ownerOf(steamId).isPresent()) {
			throw ApiException.conflict("steam-linked-elsewhere", "That Steam account is linked to another user");
		}
		SteamClient.Player player = call(() -> steam.player(cipher.decrypt(key), steamId))
			.orElseThrow(() -> ApiException.unprocessable("steam-link-failed", "Unknown Steam account"));
		try {
			store.link(userId, steamId, player.name().isBlank() ? "Steam" : cut(player.name(), 200),
					profileUrl(player.url()), clock.instant());
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("steam-linked-elsewhere", "That Steam account is already linked");
		}
		collection.brought(userId, HOBBY);
		sync.wake();
		return view(userId);
	}

	void unlink(UUID userId) {
		if (!store.unlink(userId)) {
			throw ApiException.notFound("Steam account");
		}
	}

	SteamAccountView configure(UUID userId, Boolean autoAdd, Boolean autoStatus) {
		Account a = account(userId);
		if (autoAdd != null && autoAdd != (a.autoAddSince() != null)) {
			store.autoAdd(userId, autoAdd ? clock.instant() : null);
		}
		if (autoStatus != null) {
			store.autoStatus(userId, autoStatus);
		}
		return view(userId);
	}

	SteamAccountView requestSync(UUID userId) {
		requireEnabled();
		if (!pending(account(userId))) {
			if (!limiter.tryAcquire("steam-sync|" + userId, 6, Duration.ofHours(1))) {
				throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many updates, try again later");
			}
			store.requestSync(userId, clock.instant());
		}
		sync.wake();
		return view(userId);
	}

	// --- Ver -------------------------------------------------------------------------------------

	SteamAccountView view(UUID userId) {
		boolean enabled = enabled();
		Account a = store.account(userId).orElse(null);
		if (a == null) {
			return new SteamAccountView(enabled, false, null, null, null, false, false, false, null, 0, 0, null, null);
		}
		return new SteamAccountView(enabled, true, a.name(), a.profileUrl(), a.lastSyncAt(), a.autoAddSince() != null,
				a.autoStatus(), enabled && pending(a), a.phase(), a.phaseDone(), a.phaseTotal(), a.lastError(), stats(userId));
	}

	private SteamStatsView stats(UUID userId) {
		List<Game> games = store.games(userId);
		Map<UUID, String> tracked = tracked(userId, games);
		LocalDate today = LocalDate.now(clock);
		LocalDate since = today.minusDays(HISTORY_DAYS - 1L);
		Map<LocalDate, Integer> played = store.playtime(userId, since);
		List<SteamDayView> history = since.datesUntil(today.plusDays(1))
			.map(d -> new SteamDayView(d, played.getOrDefault(d, 0)))
			.toList();
		Map<UUID, Game> toAdd = new LinkedHashMap<>();
		games.stream()
			.filter(g -> g.itemId() != null && !tracked.containsKey(g.itemId()))
			.forEach(g -> toAdd.putIfAbsent(g.itemId(), g));
		return new SteamStatsView(games.size(), games.stream().mapToLong(Game::minutes).sum(),
				games.stream().mapToLong(Game::minutes2Weeks).sum(), games.stream().filter(g -> g.minutes() == 0).count(),
				games.stream().mapToLong(Game::unlocked).sum(), games.stream().mapToLong(Game::achievements).sum(),
				games.stream().filter(SteamService::perfect).count(), toAdd.size(),
				games.stream().filter(g -> g.itemId() == null).count(),
				collection.bare(userId, itemIds(games)).size(), statuses(toAdd), history);
	}

	/** En qué estado quedarían, del más al menos repetido. */
	private List<SteamStatusCountView> statuses(Map<UUID, Game> toAdd) {
		if (toAdd.isEmpty()) {
			return List.of();
		}
		// Todos son del mismo hobby: basta con preguntar por uno
		UUID first = toAdd.keySet().iterator().next();
		UUID hobby = items.find(first).map(ItemSummary::hobbyId).orElse(null);
		return toAdd.values()
			.stream()
			.collect(Collectors.groupingBy(SteamService::suggestedStatus, Collectors.counting()))
			.entrySet()
			.stream()
			.map(e -> new SteamStatusCountView(statusIn(hobby, e.getKey()), e.getValue()))
			.filter(v -> v.status() != null)
			.sorted(Comparator.comparingLong(SteamStatusCountView::games).reversed())
			.toList();
	}

	private String statusIn(UUID hobby, String status) {
		return hobby == null ? null : collection.statusIn(hobby, status);
	}

	enum Filter {

		ALL, TO_ADD, UNPLAYED, PERFECT, NOT_FOUND

	}

	enum Sort {

		PLAYTIME, RECENT, NAME, ACHIEVEMENTS

	}

	PageResponse<SteamGameView> games(UUID userId, String q, Filter filter, Sort sort, int page, int size) {
		account(userId);
		List<Game> all = store.games(userId);
		Map<UUID, String> tracked = tracked(userId, all);
		String text = plain(q);
		List<Game> rows = all.stream()
			.filter(g -> text.isEmpty() || plain(g.name()).contains(text))
			.filter(g -> switch (filter) {
				case ALL -> true;
				case TO_ADD -> g.itemId() != null && !tracked.containsKey(g.itemId());
				case UNPLAYED -> g.minutes() == 0;
				case PERFECT -> perfect(g);
				case NOT_FOUND -> g.itemId() == null;
			})
			.sorted(comparator(sort))
			.toList();
		int length = Math.clamp(size, 1, 100);
		int index = Math.clamp(page, 0, 100_000);
		List<Game> slice = rows.stream().skip((long) index * length).limit(length).toList();
		return new PageResponse<>(views(slice, tracked), index, length, rows.size(), (rows.size() + length - 1) / length);
	}

	private static Comparator<Game> comparator(Sort sort) {
		Comparator<Game> byName = Comparator.comparing((Game g) -> plain(g.name())).thenComparing(Game::appId);
		return switch (sort) {
			case NAME -> byName;
			case PLAYTIME -> Comparator.comparingInt(Game::minutes).reversed().thenComparing(byName);
			case RECENT -> Comparator.comparing(Game::lastPlayedAt, Comparator.nullsLast(Comparator.reverseOrder()))
				.thenComparing(byName);
			case ACHIEVEMENTS -> Comparator
				.comparingDouble((Game g) -> g.achievements() == 0 ? -1 : (double) g.unlocked() / g.achievements())
				.reversed()
				.thenComparing(byName);
		};
	}

	/** Lo que se ha jugado en Steam a un item, si la persona lo tiene allí. */
	Optional<SteamGameView> gameOfItem(UUID userId, UUID itemId) {
		List<Game> games = store.gamesOfItem(userId, itemId).stream().limit(1).toList();
		return views(games, tracked(userId, games)).stream().findFirst();
	}

	/** Logros de un juego: primero los conseguidos, del más reciente al más antiguo. */
	List<SteamAchievementView> achievements(UUID userId, String appId) {
		store.game(userId, appId).orElseThrow(() -> ApiException.notFound("Steam game"));
		Map<String, Long> unlocked = store.unlocked(userId, appId);
		return store.achievementDefs(appId).stream().map(d -> {
			Long at = unlocked.get(d.id());
			String description = I18n.resolve(d.description());
			return new SteamAchievementView(d.id(), I18n.resolve(d.name()),
					description == null || description.isBlank() ? null : description, at != null,
					at == null || at == 0 ? null : Instant.ofEpochSecond(at));
		})
			.sorted(Comparator.comparing(SteamAchievementView::unlocked)
				.reversed()
				.thenComparing(SteamAchievementView::unlockedAt, Comparator.nullsLast(Comparator.reverseOrder())))
			.toList();
	}

	// --- Seguimiento --------------------------------------------------------------------------------

	/**
	 * Pone el estado de los juegos. Nunca entran en la colección, que es para lo físico (ADR-243).
	 * @param appIds null = todos los que no tienen
	 * @param status el mismo para todos, o null: según lo jugado
	 * @param statuses el de alguno en concreto (puede ser null)
	 */
	SteamAddResultView add(UUID userId, List<String> appIds, String status, Map<String, String> statuses) {
		account(userId);
		if (appIds != null && appIds.size() > MAX_ADD || statuses != null && statuses.size() > MAX_ADD) {
			throw ApiException.badRequest("validation", "appIds: at most " + MAX_ADD);
		}
		Set<String> wanted = appIds == null ? null : new HashSet<>(appIds);
		return dated(userId, each(store.games(userId)
			.stream()
			.filter(g -> g.itemId() != null && (wanted == null || wanted.contains(g.appId())))
			.toList(), g -> {
				String chosen = statuses == null ? null : statuses.get(g.appId());
				return collection.track(userId, g.itemId(),
						chosen != null ? chosen : status != null ? status : suggestedStatus(g));
			}));
	}

	/** Lo que entró de Steam en la colección cuando iba allí: sale y se queda con su estado. */
	SteamAddResultView takeOut(UUID userId) {
		account(userId);
		List<Game> games = store.games(userId);
		Set<UUID> bare = collection.bare(userId, itemIds(games));
		return dated(userId, each(games.stream().filter(g -> g.itemId() != null && bare.contains(g.itemId())).toList(), g -> {
			// Primero el estado: sin él ni colección, no quedaría nada suyo
			collection.track(userId, g.itemId(), suggestedStatus(g));
			collection.takeOut(userId, g.itemId());
			return true;
		}));
	}

	/** Y cuándo se empezó y se terminó cada uno, si se sabe. */
	private SteamAddResultView dated(UUID userId, SteamAddResultView result) {
		collection.fillDates(userId, store.playedDates(userId, clock.getZone()));
		collection.achieved(userId, store.achieved(userId, null));
		return result;
	}

	private static SteamAddResultView each(List<Game> games, java.util.function.Predicate<Game> action) {
		int changed = 0;
		int failed = 0;
		String error = null;
		for (Game g : games) {
			try {
				if (action.test(g)) {
					changed++;
				}
			}
			catch (ApiException ex) {
				failed++;
				error = ex.type();
			}
		}
		return new SteamAddResultView(changed, failed, error);
	}

	/** Con todos los logros, terminado; jugado estas dos semanas, en curso; sin estrenar, pendiente; el resto, en pausa. */
	static String suggestedStatus(Game g) {
		return perfect(g) ? "COMPLETED" : g.minutes2Weeks() > 0 ? "IN_PROGRESS" : g.minutes() == 0 ? "PLANNED" : "ON_HOLD";
	}

	// --- Administración ---------------------------------------------------------------------------------

	/** Guarda la clave, si Steam la acepta. Vacía = quitarla. */
	void saveKey(String key, UUID adminId) {
		String clean = key == null ? "" : key.strip();
		if (!clean.isEmpty()) {
			if (!clean.matches("[A-Za-z0-9]{16,64}")) {
				throw ApiException.unprocessable(SteamException.KEY, "apiKey: 32 letters and digits");
			}
			// La cuenta de ejemplo de la documentación de Steam: solo para ver si acepta la clave
			call(() -> steam.player(clean, "76561197960435530"));
		}
		store.saveApiKey(clean.isEmpty() ? null : cipher.encrypt(clean), adminId, clock.instant());
		sync.wake();
	}

	boolean enabled() {
		return store.apiKey() != null;
	}

	long accounts() {
		return store.accounts();
	}

	// --- Internos -----------------------------------------------------------------------------------------

	private byte[] requireEnabled() {
		byte[] key = store.apiKey();
		if (key == null) {
			throw ApiException.unprocessable("steam-disabled", "Steam is not configured on this server");
		}
		return key;
	}

	private Account account(UUID userId) {
		return store.account(userId).orElseThrow(() -> ApiException.notFound("Steam account"));
	}

	/** En cola o en marcha: la fecha de la siguiente solo se mueve al terminar. */
	private boolean pending(Account a) {
		return !a.nextSyncAt().isAfter(clock.instant());
	}

	static boolean perfect(Game g) {
		return g.achievements() > 0 && g.unlocked() >= g.achievements();
	}

	private Map<UUID, String> tracked(UUID userId, List<Game> games) {
		return insights.trackingStatuses(userId, itemIds(games));
	}

	private static List<UUID> itemIds(List<Game> games) {
		return games.stream().map(Game::itemId).filter(Objects::nonNull).distinct().toList();
	}

	private List<SteamGameView> views(List<Game> games, Map<UUID, String> tracked) {
		Map<UUID, ItemSummary> found = items.find(games.stream().map(Game::itemId).filter(Objects::nonNull).toList());
		return games.stream().map(g -> {
			ItemSummary item = g.itemId() == null ? null : found.get(g.itemId());
			String hobby = item == null ? null
					: hobbies.contentType(item.contentTypeId())
						.map(HobbyCatalog.ContentTypeSummary::hobbySlug)
						.orElse(null);
			return new SteamGameView(g.appId(), g.name(), item == null ? null : item.id(), hobby,
					item == null ? null : FileCatalog.thumbUrl(item.coverFileId()),
					item != null && tracked.containsKey(item.id()),
					item == null ? null
							: tracked.containsKey(item.id()) ? tracked.get(item.id())
									: statusIn(item.hobbyId(), suggestedStatus(g)),
					g.minutes(), g.minutes2Weeks(), g.lastPlayedAt(),
					g.unlocked(), g.achievements());
		}).toList();
	}

	private static <T> T call(java.util.function.Supplier<T> action) {
		try {
			return action.get();
		}
		catch (SteamException ex) {
			throw SteamException.KEY.equals(ex.code()) ? ApiException.unprocessable(ex.code(), ex.getMessage())
					: new ApiException(HttpStatus.BAD_GATEWAY, ex.code(), ex.getMessage());
		}
	}

	private String returnTo(String state) {
		return props.frontendUrl() + "/api/v1/auth/steam/callback?state=" + enc(state);
	}

	/** Dato cifrado y autenticado que viaja por el navegador; {@code purpose} evita usar uno en el sitio del otro. */
	private String token(String purpose, UUID userId, String steamId, boolean app, Duration ttl) {
		Map<String, Object> data = new HashMap<>();
		data.put("p", "steam-" + purpose);
		data.put("u", userId.toString());
		data.put("s", steamId);
		data.put("app", app);
		data.put("exp", clock.instant().plus(ttl).getEpochSecond());
		return Base64.getUrlEncoder().withoutPadding().encodeToString(cipher.encrypt(json.writeValueAsString(data)));
	}

	/** null si no es nuestro, es de otro paso o ha caducado. */
	private JsonNode read(String purpose, String token) {
		if (token == null || token.length() > 2000) {
			return null;
		}
		try {
			JsonNode data = json.readTree(cipher.decrypt(Base64.getUrlDecoder().decode(token)));
			return ("steam-" + purpose).equals(data.path("p").asString(""))
					&& data.path("exp").asLong(0) >= clock.instant().getEpochSecond() ? data : null;
		}
		catch (RuntimeException ex) {
			return null;
		}
	}

	/** Solo direcciones del propio Steam: se enseña como enlace. */
	static String profileUrl(String url) {
		return url != null && url.startsWith("https://steamcommunity.com/") && url.length() <= 500 ? url : null;
	}

	static String cut(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}

	private static String plain(String s) {
		return s == null ? ""
				: Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

}
