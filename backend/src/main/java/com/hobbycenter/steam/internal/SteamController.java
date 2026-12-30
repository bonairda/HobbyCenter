package com.hobbycenter.steam.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.mobile.AppReturns;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;
import com.hobbycenter.steam.internal.SteamDtos.SteamAccountView;
import com.hobbycenter.steam.internal.SteamDtos.SteamAchievementView;
import com.hobbycenter.steam.internal.SteamDtos.SteamAddRequest;
import com.hobbycenter.steam.internal.SteamDtos.SteamAddResultView;
import com.hobbycenter.steam.internal.SteamDtos.SteamConfigRequest;
import com.hobbycenter.steam.internal.SteamDtos.SteamConfirmRequest;
import com.hobbycenter.steam.internal.SteamDtos.SteamGameView;
import com.hobbycenter.steam.internal.SteamDtos.SteamLinkRequest;
import com.hobbycenter.steam.internal.SteamDtos.SteamLinkView;
import com.hobbycenter.steam.internal.SteamDtos.SteamSettingsRequest;
import com.hobbycenter.steam.internal.SteamDtos.SteamSettingsView;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Steam (ADR-133): mi cuenta, mis juegos y logros, y la clave del servidor. */
@RestController
@RequestMapping("/api/v1")
class SteamController {

	private final SteamService service;

	private final AppReturns returns;

	SteamController(SteamService service, AppReturns returns) {
		this.service = service;
		this.returns = returns;
	}

	/** Vuelta desde Steam: una visita del navegador, sin sesión (la comprueba {@code /me/steam/confirm}). */
	@Hidden
	@GetMapping("/auth/steam/callback")
	ResponseEntity<Void> steamCallback(@RequestParam(required = false) String state, HttpServletRequest request) {
		Map<String, String> openid = new HashMap<>();
		request.getParameterMap().forEach((name, values) -> {
			if (name.startsWith("openid.") && values.length == 1) {
				openid.put(name, values[0]);
			}
		});
		String location = service.callback(state, openid);
		int page = location.indexOf("/auth/app-callback");
		if (page >= 0) {
			returns.remember(state, location.substring(page));
		}
		return ResponseEntity.status(HttpStatus.FOUND)
			.header(HttpHeaders.LOCATION, location)
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.build();
	}

	@GetMapping("/me/steam")
	SteamAccountView getMySteam() {
		return service.view(CurrentUser.id());
	}

	/** Dirección de Steam para vincular la cuenta. */
	@PostMapping("/me/steam/link")
	SteamLinkView startSteamLink(@RequestBody SteamLinkRequest r) {
		return new SteamLinkView(service.linkUrl(CurrentUser.id(), r.app()));
	}

	@PostMapping("/me/steam/confirm")
	SteamAccountView confirmSteamLink(@RequestBody @Valid SteamConfirmRequest r) {
		return service.confirm(CurrentUser.id(), r.code());
	}

	@PutMapping("/me/steam")
	SteamAccountView updateMySteam(@RequestBody SteamConfigRequest r) {
		return service.configure(CurrentUser.id(), r.autoAdd(), r.autoStatus());
	}

	@DeleteMapping("/me/steam")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unlinkMySteam() {
		service.unlink(CurrentUser.id());
	}

	@PostMapping("/me/steam/sync")
	@ResponseStatus(HttpStatus.ACCEPTED)
	SteamAccountView syncMySteam() {
		return service.requestSync(CurrentUser.id());
	}

	@GetMapping("/me/steam/games")
	PageResponse<SteamGameView> listMySteamGames(@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "ALL") SteamService.Filter filter,
			@RequestParam(defaultValue = "PLAYTIME") SteamService.Sort sort, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size) {
		return service.games(CurrentUser.id(), q, filter, sort, page, size);
	}

	/** Pone el estado de mis juegos: el elegido o, si no, según lo jugado. */
	@PostMapping("/me/steam/games/add")
	SteamAddResultView addSteamGames(@RequestBody SteamAddRequest r) {
		return service.add(CurrentUser.id(), r.appIds(), r.status(), r.statuses());
	}

	/** Saca de mi colección lo que entró desde Steam y le deja su estado. */
	@PostMapping("/me/steam/games/take-out")
	SteamAddResultView takeSteamGamesOut() {
		return service.takeOut(CurrentUser.id());
	}

	@GetMapping("/me/steam/games/{appId}/achievements")
	List<SteamAchievementView> listMySteamAchievements(@PathVariable String appId) {
		return service.achievements(CurrentUser.id(), appId);
	}

	/** Lo jugado en Steam a un item del catálogo; 204 si no lo tengo allí. */
	@GetMapping("/me/steam/items/{itemId}")
	ResponseEntity<SteamGameView> getMySteamItem(@PathVariable UUID itemId) {
		return service.gameOfItem(CurrentUser.id(), itemId)
			.map(ResponseEntity::ok)
			.orElseGet(() -> ResponseEntity.noContent().build());
	}

	@GetMapping("/admin/steam")
	@PreAuthorize("hasAuthority('integration.manage')")
	SteamSettingsView getSteamSettings() {
		return new SteamSettingsView(service.enabled(), service.accounts());
	}

	@PutMapping("/admin/steam")
	@PreAuthorize("hasAuthority('integration.manage')")
	SteamSettingsView updateSteamSettings(@RequestBody SteamSettingsRequest r) {
		service.saveKey(r.apiKey(), CurrentUser.id());
		return getSteamSettings();
	}

}
