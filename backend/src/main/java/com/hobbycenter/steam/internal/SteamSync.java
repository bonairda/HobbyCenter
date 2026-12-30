package com.hobbycenter.steam.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.CollectionTransfers.Played;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.content.ItemCatalog.SimilarItem;
import com.hobbycenter.content.ItemCatalog.Wanted;
import com.hobbycenter.integration.SteamCatalog;
import com.hobbycenter.integration.SteamCatalog.SteamCatalogUnavailable;
import com.hobbycenter.shared.crypto.SecretCipher;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.steam.internal.SteamClient.OwnedGame;
import com.hobbycenter.steam.internal.SteamClient.PlayerAchievement;
import com.hobbycenter.steam.internal.SteamStore.Account;
import com.hobbycenter.steam.internal.SteamStore.AchievementDef;
import com.hobbycenter.steam.internal.SteamStore.Game;

/**
 * Actualiza las cuentas de Steam en segundo plano (ADR-133), de una en una: juegos y horas, qué item
 * del catálogo es cada juego (importando los que falten) y logros de lo que se ha jugado desde la
 * última vez. La cuenta se toma en la base de datos, así que vale con varias instancias y, si el
 * servidor se apaga a medias, se retoma.
 */
@Component
class SteamSync implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(SteamSync.class);

	/** Sin señales durante este tiempo, la actualización se da por cortada. */
	static final Duration STALE = Duration.ofMinutes(10);

	/** Un juego que no está en el catálogo se vuelve a buscar pasado este tiempo. */
	private static final Duration RETRY_UNKNOWN = Duration.ofDays(7);

	private static final Duration RETRY_FAILED = Duration.ofHours(3);

	/** Sin entrar en un juego este tiempo, se ha dejado: las dos semanas que cuenta Steam. */
	private static final Duration IDLE = Duration.ofDays(14);

	/** Importar un juego descarga sus imágenes: tandas cortas para dar señales a menudo. */
	private static final int CATALOG_BATCH = 20;

	private final SteamStore store;

	private final SteamClient steam;

	private final SteamCatalog catalog;

	private final ItemCatalog items;

	private final CollectionTransfers collection;

	private final SecretCipher cipher;

	private final SteamProperties props;

	private final Clock clock;

	private final AtomicBoolean busy = new AtomicBoolean();

	private final ExecutorService executor = Executors
		.newSingleThreadExecutor(Thread.ofPlatform().name("steam-sync").daemon(true).factory());

	SteamSync(SteamStore store, SteamClient steam, SteamCatalog catalog, ItemCatalog items, CollectionTransfers collection,
			SecretCipher cipher, SteamProperties props, Clock clock) {
		this.store = store;
		this.steam = steam;
		this.catalog = catalog;
		this.items = items;
		this.collection = collection;
		this.cipher = cipher;
		this.props = props;
		this.clock = clock;
	}

	/** Busca cuentas por actualizar; si ya hay una en marcha en esta instancia, ella sigue con el resto. */
	@Scheduled(fixedDelay = 20, initialDelay = 30, timeUnit = TimeUnit.SECONDS)
	void wake() {
		if (!busy.compareAndSet(false, true)) {
			return;
		}
		try {
			executor.submit(() -> {
				try {
					drain();
				}
				catch (RuntimeException ex) {
					log.error("Steam sync failed", ex);
				}
				finally {
					busy.set(false);
				}
			});
		}
		catch (RuntimeException ex) {
			busy.set(false);
			throw ex;
		}
	}

	private void drain() {
		byte[] encrypted = store.apiKey();
		if (encrypted == null) {
			return;
		}
		String key = cipher.decrypt(encrypted);
		while (!Thread.currentThread().isInterrupted()) {
			Account account = store.claim(clock.instant(), clock.instant().minus(STALE)).orElse(null);
			if (account == null) {
				return;
			}
			sync(key, account);
		}
	}

	/** La persona ha desvinculado la cuenta a mitad. */
	private static class Unlinked extends RuntimeException {

		Unlinked() {
			super(null, null, false, false);
		}

	}

	private void sync(String key, Account account) {
		String error = null;
		try {
			run(key, account);
		}
		catch (Unlinked ex) {
			return;
		}
		catch (SteamException ex) {
			error = ex.code();
		}
		catch (SteamCatalogUnavailable ex) {
			log.warn("Steam sync: the games source is not available: {}", ex.getMessage());
			error = "steam-catalog-unavailable";
		}
		catch (RuntimeException ex) {
			log.error("Steam sync failed for {}", account.userId(), ex);
			error = SteamException.UNAVAILABLE;
		}
		Instant now = clock.instant();
		store.finish(account.userId(), account.steamId(), error, now.plus(error == null ? props.syncEvery() : RETRY_FAILED), now);
	}

	private void run(String key, Account account) {
		UUID user = account.userId();
		steam.player(key, account.steamId())
			.filter(p -> !p.name().isBlank())
			.ifPresent(p -> store.rename(user, SteamService.cut(p.name(), 200), SteamService.profileUrl(p.url())));
		List<OwnedGame> owned = steam.ownedGames(key, account.steamId());
		step(account, "GAMES", 0, owned.size());
		store.saveGames(user, owned, store.games(user).isEmpty(), LocalDate.now(clock), clock.instant());
		// Los logros no dependen del catálogo: si la fuente falla, se traen igual
		SteamCatalogUnavailable failed = null;
		try {
			resolve(account);
		}
		catch (SteamCatalogUnavailable ex) {
			failed = ex;
		}
		if (account.autoAddSince() != null) {
			addNew(user, account.autoAddSince());
		}
		achievements(key, account);
		// Con los logros ya puestos al día: con todos, es completado
		if (account.autoStatus()) {
			follow(user);
		}
		collection.fillDates(user, store.playedDates(user, clock.getZone()));
		collection.achieved(user, store.achieved(user, null));
		if (failed != null) {
			throw failed;
		}
	}

	private void step(Account account, String phase, int done, int total) {
		if (!store.progress(account.userId(), account.steamId(), phase, done, total, clock.instant())) {
			throw new Unlinked();
		}
	}

	// --- Catálogo -------------------------------------------------------------------------------

	private void resolve(Account account) {
		UUID user = account.userId();
		Set<UUID> known = new HashSet<>();
		store.games(user).stream().map(Game::itemId).filter(java.util.Objects::nonNull).forEach(known::add);
		Map<UUID, ItemSummary> alive = items.find(known);
		store.forgetItems(known.stream().filter(id -> !alive.containsKey(id) || !alive.get(id).published()).toList());

		List<Game> pending = store.unresolved(user, clock.instant().minus(RETRY_UNKNOWN));
		UUID gameType = catalog.gameType();
		boolean source = catalog.available();
		SteamCatalogUnavailable failed = null;
		for (int i = 0; i < pending.size(); i += CATALOG_BATCH) {
			step(account, "CATALOG", i, pending.size());
			List<Game> batch = pending.subList(i, Math.min(pending.size(), i + CATALOG_BATCH));
			Map<String, UUID> found = new HashMap<>();
			if (source) {
				try {
					found.putAll(catalog.resolve(batch.stream().map(Game::appId).toList(), user));
				}
				catch (SteamCatalogUnavailable ex) {
					// Los que ya están en el catálogo se encuentran igual por el nombre; el resto, en la siguiente
					failed = ex;
					source = false;
				}
			}
			if (gameType != null) {
				byTitle(gameType, batch.stream().filter(g -> !found.containsKey(g.appId())).toList(), found);
			}
			for (Game g : batch) {
				UUID item = found.get(g.appId());
				if (item != null || source) {
					store.resolved(g.appId(), item, clock.instant());
				}
			}
		}
		if (failed != null) {
			throw failed;
		}
	}

	/** Los que no conoce la fuente, por el nombre; solo si es el mismo, para no confundir una secuela. */
	private void byTitle(UUID gameType, List<Game> games, Map<String, UUID> found) {
		if (games.isEmpty()) {
			return;
		}
		Map<Wanted, SimilarItem> similar = items.similarItems(gameType, null,
				games.stream().map(g -> Wanted.title(clean(g.name()))).toList());
		for (Game g : games) {
			SimilarItem match = similar.get(Wanted.title(clean(g.name())));
			ItemSummary item = match == null ? null : match.item();
			if (item != null && clean(item.title()).equalsIgnoreCase(clean(g.name()))) {
				found.put(g.appId(), item.id());
			}
		}
	}

	/** Nombre sin marcas comerciales: «DARK SOULS™ III» → «DARK SOULS III». */
	static String clean(String name) {
		return name.replaceAll("[™®©]", "").replaceAll("\\s+", " ").strip();
	}

	// --- Seguimiento --------------------------------------------------------------------------------

	/** Lo que se juega pasa a en curso, y lo que se deja {@link #IDLE}, a pendiente (ADR-382). */
	private void follow(UUID user) {
		// Lo que nunca se ha abierto en Steam se juega en otro sitio: aquí no se sabe nada de él
		collection.follow(user, store.games(user)
			.stream()
			.filter(g -> g.itemId() != null && g.minutes() > 0)
			.map(g -> new Played(g.itemId(), lastPlayed(g), SteamService.perfect(g)))
			.toList(), IDLE);
	}

	/** De lo jugado hace muchos años, Steam no dice cuándo. */
	private Instant lastPlayed(Game g) {
		return g.lastPlayedAt() != null ? g.lastPlayedAt() : g.minutes2Weeks() > 0 ? clock.instant() : Instant.EPOCH;
	}

	/** El estado de los juegos que han aparecido desde que se activó. */
	private void addNew(UUID user, Instant since) {
		for (Game g : store.games(user)) {
			if (g.itemId() == null || g.autoAdded() || g.firstSeenAt().isBefore(since)) {
				continue;
			}
			try {
				collection.track(user, g.itemId(), SteamService.suggestedStatus(g));
				store.markAutoAdded(user, g.appId());
			}
			catch (ApiException ex) {
				log.info("Steam game {} status not saved: {}", g.appId(), ex.type());
			}
		}
	}

	// --- Logros --------------------------------------------------------------------------------------

	private void achievements(String key, Account account) {
		UUID user = account.userId();
		// Sin jugar no hay logros nuevos: solo se preguntan los que han sumado minutos
		List<Game> played = store.games(user)
			.stream()
			.filter(g -> g.minutes() > 0 && (g.achievementsMinutes() == null || g.achievementsMinutes() != g.minutes()))
			.sorted(java.util.Comparator.comparingInt(Game::minutes).reversed())
			.toList();
		int done = 0;
		for (Game g : played) {
			step(account, "ACHIEVEMENTS", done++, played.size());
			try {
				achievements(key, account, g);
			}
			catch (SteamException ex) {
				if (!SteamException.UNAVAILABLE.equals(ex.code())) {
					throw ex;
				}
				// Steam falla con algunos juegos (sin logros o retirados): se salta y se vuelve a
				// preguntar en la siguiente, sin cortar la actualización de lo demás
				log.warn("Steam sync: achievements of app {} skipped: {}", g.appId(), ex.getMessage());
			}
		}
	}

	/** Logros de un juego: sus nombres (si han cambiado) y los conseguidos. */
	private void achievements(String key, Account account, Game g) {
		UUID user = account.userId();
		List<PlayerAchievement> mine = steam.achievements(key, account.steamId(), g.appId(), "spanish");
		Map<String, Long> unlocked = new LinkedHashMap<>();
		mine.stream()
			.filter(a -> a.unlockedAt() != null)
			.forEach(a -> unlocked.put(a.id(), a.unlockedAt().getEpochSecond()));
		Set<String> known = new HashSet<>(store.achievementDefs(g.appId()).stream().map(AchievementDef::id).toList());
		if (!known.equals(new HashSet<>(mine.stream().map(PlayerAchievement::id).toList()))) {
			store.saveAchievementDefs(g.appId(),
					defs(mine, steam.achievements(key, account.steamId(), g.appId(), "english")));
		}
		store.saveUnlocked(user, g.appId(), unlocked, mine.size(), g.minutes());
	}

	private static List<AchievementDef> defs(List<PlayerAchievement> es, List<PlayerAchievement> en) {
		Map<String, PlayerAchievement> english = new HashMap<>();
		en.forEach(a -> english.put(a.id(), a));
		List<AchievementDef> out = new ArrayList<>();
		for (PlayerAchievement a : es) {
			PlayerAchievement b = english.getOrDefault(a.id(), a);
			out.add(new AchievementDef(a.id(), Map.of("es", a.name(), "en", b.name()),
					Map.of("es", a.description(), "en", b.description())));
		}
		return out;
	}

	@Override
	public void destroy() throws InterruptedException {
		executor.shutdownNow();
		executor.awaitTermination(10, TimeUnit.SECONDS);
	}

}
