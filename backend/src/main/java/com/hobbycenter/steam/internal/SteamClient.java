package com.hobbycenter.steam.internal;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * API web de Steam y su OpenID. La clave viaja en la dirección (Steam no admite otra cosa con todas
 * sus llamadas), así que las direcciones no se escriben nunca en el registro ni en los errores.
 */
@Component
class SteamClient {

	private static final int ATTEMPTS = 3;

	private final SteamProperties props;

	private final JsonMapper json;

	private final Clock clock;

	private final HttpClient http;

	private Instant lastRequest = Instant.EPOCH;

	SteamClient(SteamProperties props, JsonMapper json, Clock clock) {
		this.props = props;
		this.json = json;
		this.clock = clock;
		this.http = HttpClient.newBuilder().connectTimeout(props.timeout()).build();
	}

	record Player(String name, String url) {
	}

	/** @param minutes2Weeks minutos de las dos últimas semanas */
	record OwnedGame(String appId, String name, int minutes, int minutes2Weeks, Instant lastPlayed) {
	}

	/** @param unlockedAt null = sin conseguir */
	record PlayerAchievement(String id, String name, String description, Instant unlockedAt) {
	}

	/** Nombre y perfil de una cuenta; vacío si no existe. */
	Optional<Player> player(String key, String steamId) {
		Response r = get("/ISteamUser/GetPlayerSummaries/v2/?key=" + enc(key) + "&steamids=" + enc(steamId));
		requireOk(r);
		JsonNode p = r.body().path("response").path("players").path(0);
		return p.isMissingNode() ? Optional.empty()
				: Optional.of(new Player(p.path("personaname").asString(""), p.path("profileurl").asString("")));
	}

	List<OwnedGame> ownedGames(String key, String steamId) {
		Response r = get("/IPlayerService/GetOwnedGames/v1/?key=" + enc(key) + "&steamid=" + enc(steamId)
				+ "&include_appinfo=1&include_played_free_games=1&format=json");
		requireOk(r);
		JsonNode response = r.body().path("response");
		// Con los detalles de los juegos en privado, Steam contesta 200 y nada dentro
		if (!response.has("game_count")) {
			throw new SteamException(SteamException.PRIVATE, "Game details are not public");
		}
		List<OwnedGame> games = new ArrayList<>();
		for (JsonNode g : response.path("games")) {
			String id = g.path("appid").asString("");
			if (!id.matches("\\d{1,12}")) {
				continue;
			}
			long last = g.path("rtime_last_played").asLong(0);
			String name = g.path("name").asString("").strip();
			games.add(new OwnedGame(id, name.isEmpty() ? "Steam " + id : name.length() > 300 ? name.substring(0, 300) : name,
					Math.max(0, g.path("playtime_forever").asInt(0)), Math.max(0, g.path("playtime_2weeks").asInt(0)),
					// Steam pone el día 1 (86400) en los que no sabe cuándo se jugaron
					last <= 86_400 ? null : Instant.ofEpochSecond(last)));
		}
		return games;
	}

	/** Logros de un juego; vacío si el juego no tiene. */
	List<PlayerAchievement> achievements(String key, String steamId, String appId, String language) {
		Response r = get("/ISteamUserStats/GetPlayerAchievements/v1/?key=" + enc(key) + "&steamid=" + enc(steamId) + "&appid="
				+ enc(appId) + "&l=" + enc(language));
		JsonNode stats = r.body() == null ? null : r.body().path("playerstats");
		if (r.status() == 403 && stats != null && stats.isObject()) {
			throw new SteamException(SteamException.PRIVATE, "Game details are not public");
		}
		// 400: «Requested app does not have any stats»
		if (r.status() == 400 && stats != null && stats.isObject()) {
			return List.of();
		}
		requireOk(r);
		List<PlayerAchievement> out = new ArrayList<>();
		for (JsonNode a : r.body().path("playerstats").path("achievements")) {
			long at = a.path("unlocktime").asLong(0);
			boolean achieved = a.path("achieved").asInt(0) == 1;
			String id = a.path("apiname").asString("");
			if (!id.isEmpty()) {
				out.add(new PlayerAchievement(id, a.path("name").asString(id).strip(), a.path("description").asString("").strip(),
						// Conseguido hace tanto que Steam no guardó la fecha
						achieved ? Instant.ofEpochSecond(Math.max(0, at)) : null));
			}
		}
		return out;
	}

	/** Pregunta a Steam si la respuesta de OpenID es suya (solo lo confirma una vez). */
	boolean confirms(Map<String, String> openid) {
		String form = openid.entrySet()
			.stream()
			.map(e -> enc(e.getKey()) + "=" + enc("openid.mode".equals(e.getKey()) ? "check_authentication" : e.getValue()))
			.collect(Collectors.joining("&"));
		HttpRequest request = HttpRequest.newBuilder(URI.create(props.openidUrl()))
			.timeout(props.timeout())
			.header("Content-Type", "application/x-www-form-urlencoded")
			.POST(HttpRequest.BodyPublishers.ofString(form))
			.build();
		try {
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			return response.statusCode() == 200 && response.body().lines().anyMatch("is_valid:true"::equals);
		}
		catch (IOException ex) {
			throw new SteamException(SteamException.UNAVAILABLE, "Steam sign-in is not responding");
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new SteamException(SteamException.UNAVAILABLE, "Interrupted");
		}
	}

	// --- HTTP ---------------------------------------------------------------------------

	/** @param body null si no es JSON */
	private record Response(int status, JsonNode body) {
	}

	private static void requireOk(Response r) {
		if (r.status() == 401 || r.status() == 403) {
			throw new SteamException(SteamException.KEY, "Steam rejected the key");
		}
		if (r.status() != 200 || r.body() == null) {
			throw new SteamException(SteamException.UNAVAILABLE, "Steam responded " + r.status());
		}
	}

	private Response get(String path) {
		HttpRequest request = HttpRequest.newBuilder(URI.create(props.apiUrl() + path))
			.timeout(props.timeout())
			.header("Accept", "application/json")
			.GET()
			.build();
		for (int attempt = 1;; attempt++) {
			pace();
			try {
				HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
				int status = response.statusCode();
				if ((status == 429 || status >= 500) && attempt < ATTEMPTS) {
					sleep(Duration.ofSeconds(2L * attempt));
					continue;
				}
				return new Response(status, parse(response.body()));
			}
			catch (IOException ex) {
				if (attempt == ATTEMPTS) {
					// Sin la causa: su texto puede llevar la dirección, y con ella la clave
					throw new SteamException(SteamException.UNAVAILABLE, "Steam is not responding");
				}
				sleep(Duration.ofSeconds(attempt));
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new SteamException(SteamException.UNAVAILABLE, "Interrupted");
			}
		}
	}

	private JsonNode parse(String body) {
		try {
			JsonNode node = json.readTree(body);
			return node != null && node.isObject() ? node : null;
		}
		catch (JacksonException ex) {
			return null;
		}
	}

	private void pace() {
		Duration wait;
		synchronized (this) {
			Instant now = clock.instant();
			Instant next = lastRequest.plus(props.minInterval());
			wait = next.isAfter(now) ? Duration.between(now, next) : Duration.ZERO;
			lastRequest = now.plus(wait);
		}
		if (!wait.isZero()) {
			sleep(wait);
		}
	}

	private static void sleep(Duration d) {
		try {
			Thread.sleep(d);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new SteamException(SteamException.UNAVAILABLE, "Interrupted");
		}
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

}
