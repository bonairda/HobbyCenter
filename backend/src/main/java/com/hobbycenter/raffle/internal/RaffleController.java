package com.hobbycenter.raffle.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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

import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Los sorteos para la gente ({@code /raffles}) y para la administración ({@code /admin/raffles}). */
@RestController
@RequestMapping("/api/v1")
class RaffleController {

	private static final String MANAGE = "hasAuthority('notification.broadcast')";

	private final RaffleService raffles;

	RaffleController(RaffleService raffles) {
		this.raffles = raffles;
	}

	record RaffleWinnerView(@Schema(requiredMode = REQUIRED) String username,
			@Schema(requiredMode = REQUIRED) String displayName, String avatarUrl) {
	}

	/** Quién puede participar: todo el mundo, solo Premium o las personas elegidas (ADR-327). */
	enum RaffleAccess {

		OPEN, PREMIUM, SELECTED

	}

	/** Quién lo organiza: una tienda o una persona. */
	record RaffleHostView(@Schema(requiredMode = REQUIRED) String name, @Schema(requiredMode = REQUIRED) String url) {
	}

	/**
	 * @param winners nombres de los premiados, cuando ya se ha sorteado
	 * @param host quién lo organiza; vacío, el equipo de HobbyCenter
	 * @param own si lo organiza quien mira (o su tienda): no puede participar
	 */
	record RaffleView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String text, String terms, String imageUrl, String link,
			@Schema(requiredMode = REQUIRED) Instant endsAt, @Schema(requiredMode = REQUIRED) int prizes,
			@Schema(requiredMode = REQUIRED) long entries, @Schema(requiredMode = REQUIRED) boolean open,
			@Schema(requiredMode = REQUIRED) boolean drawn, @Schema(requiredMode = REQUIRED) boolean entered,
			@Schema(requiredMode = REQUIRED) boolean won, @Schema(requiredMode = REQUIRED) List<RaffleWinnerView> winners,
			RaffleHostView host, @Schema(requiredMode = REQUIRED) boolean own,
			@Schema(requiredMode = REQUIRED) RaffleAccess access) {
	}

	record RaffleSegment(@Schema(requiredMode = REQUIRED) String key, String param) {
	}

	/**
	 * @param link a dónde lleva el botón de la ventana: una ruta de la app o una dirección https; vacío, al sorteo
	 * @param segments quién lo ve y puede entrar (en todos a la vez); vacío, todas las personas
	 * @param popup si sale una ventana la primera vez que entra cada persona
	 * @param autoDraw si los ganadores se sacan solos al terminar
	 * @param access quién puede participar; vacío, todo el mundo
	 * @param people usuarios elegidos, con {@code access} SELECTED
	 */
	record RaffleRequest(Map<String, String> title, Map<String, String> text, Map<String, String> terms, UUID imageId,
			String link, List<RaffleSegment> segments, Instant startsAt, Instant endsAt, Integer prizes, Boolean popup,
			Boolean autoDraw, Boolean published, RaffleAccess access, List<String> people) {
	}

	enum RaffleState {

		DRAFT, SCHEDULED, OPEN, ENDED, DRAWN

	}

	record AdminRaffleView(@Schema(requiredMode = REQUIRED) UUID id,
			@Schema(requiredMode = REQUIRED) Map<String, String> title,
			@Schema(requiredMode = REQUIRED) Map<String, String> text,
			@Schema(requiredMode = REQUIRED) Map<String, String> terms, UUID imageId, String imageUrl, String link,
			@Schema(requiredMode = REQUIRED) List<RaffleSegment> segments,
			@Schema(requiredMode = REQUIRED) Instant startsAt, @Schema(requiredMode = REQUIRED) Instant endsAt,
			@Schema(requiredMode = REQUIRED) int prizes, @Schema(requiredMode = REQUIRED) boolean popup,
			@Schema(requiredMode = REQUIRED) boolean autoDraw, @Schema(requiredMode = REQUIRED) boolean published,
			@Schema(requiredMode = REQUIRED) RaffleState state, @Schema(requiredMode = REQUIRED) long entries,
			@Schema(requiredMode = REQUIRED) long seen,
			@Schema(requiredMode = REQUIRED) List<RaffleWinnerView> winners, RaffleHostView host,
			@Schema(requiredMode = REQUIRED) RaffleAccess access,
			@Schema(requiredMode = REQUIRED) List<RaffleWinnerView> people) {
	}

	/** Por qué no puede organizar sorteos ahora mismo. */
	enum RaffleHostBlock {

		NOT_VERIFIED, NOT_ENABLED, NOT_EDITOR

	}

	/** @param blocked vacío si puede organizarlos */
	record HostedRafflesView(RaffleHostBlock blocked,
			@Schema(requiredMode = REQUIRED) List<AdminRaffleView> raffles) {
	}

	@GetMapping("/raffles")
	List<RaffleView> listRaffles() {
		return raffles.visible(CurrentUser.id());
	}

	/** El que hay que enseñar al entrar: abierto, para esta persona y sin ver; vacío si no hay ninguno. */
	@GetMapping("/raffles/popup")
	List<RaffleView> nextRafflePopup() {
		return raffles.popup(CurrentUser.id());
	}

	@PostMapping("/raffles/{id}/seen")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void markRaffleSeen(@PathVariable UUID id) {
		raffles.seen(CurrentUser.id(), id);
	}

	@PutMapping("/raffles/{id}/entry")
	RaffleView enterRaffle(@PathVariable UUID id) {
		return raffles.enter(CurrentUser.id(), id);
	}

	@DeleteMapping("/raffles/{id}/entry")
	RaffleView leaveRaffle(@PathVariable UUID id) {
		return raffles.leave(CurrentUser.id(), id);
	}

	/** Los que organizo yo o, con {@code shop}, esa tienda (ADR-326). */
	@GetMapping("/raffles/hosted")
	HostedRafflesView listHostedRaffles(@RequestParam(required = false) String shop) {
		return raffles.hosted(CurrentUser.id(), shop);
	}

	@PostMapping("/raffles/hosted")
	@ResponseStatus(HttpStatus.CREATED)
	AdminRaffleView createHostedRaffle(@RequestParam(required = false) String shop, @RequestBody RaffleRequest r) {
		return raffles.createHosted(CurrentUser.id(), shop, r);
	}

	@PutMapping("/raffles/hosted/{id}")
	AdminRaffleView updateHostedRaffle(@PathVariable UUID id, @RequestBody RaffleRequest r) {
		return raffles.updateHosted(CurrentUser.id(), id, r);
	}

	@DeleteMapping("/raffles/hosted/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteHostedRaffle(@PathVariable UUID id) {
		raffles.deleteHosted(CurrentUser.id(), id);
	}

	@GetMapping("/admin/raffles")
	@PreAuthorize(MANAGE)
	List<AdminRaffleView> listAdminRaffles() {
		return raffles.all();
	}

	@PostMapping("/admin/raffles")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize(MANAGE)
	AdminRaffleView createRaffle(@RequestBody RaffleRequest r) {
		return raffles.save(CurrentUser.id(), null, r);
	}

	@PutMapping("/admin/raffles/{id}")
	@PreAuthorize(MANAGE)
	AdminRaffleView updateRaffle(@PathVariable UUID id, @RequestBody RaffleRequest r) {
		return raffles.save(CurrentUser.id(), id, r);
	}

	@DeleteMapping("/admin/raffles/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize(MANAGE)
	void deleteRaffle(@PathVariable UUID id) {
		raffles.delete(CurrentUser.id(), id);
	}

	/** Saca los ganadores de uno terminado. */
	@PostMapping("/admin/raffles/{id}/draw")
	@PreAuthorize(MANAGE)
	AdminRaffleView drawRaffle(@PathVariable UUID id) {
		return raffles.draw(CurrentUser.id(), id);
	}

}
