package com.hobbycenter.steam.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Vistas y peticiones de Steam (ADR-133). */
final class SteamDtos {

	private SteamDtos() {
	}

	/**
	 * @param enabled el servidor tiene clave de Steam
	 * @param syncing se está actualizando o está en cola
	 * @param phase GAMES, CATALOG o ACHIEVEMENTS mientras se actualiza
	 * @param error código del último fallo, o null
	 */
	record SteamAccountView(@Schema(requiredMode = REQUIRED) boolean enabled,
			@Schema(requiredMode = REQUIRED) boolean linked, String name, String profileUrl, Instant lastSyncAt,
			@Schema(requiredMode = REQUIRED) boolean autoAdd, @Schema(requiredMode = REQUIRED) boolean autoStatus,
			@Schema(requiredMode = REQUIRED) boolean syncing,
			String phase, @Schema(requiredMode = REQUIRED) int phaseDone,
			@Schema(requiredMode = REQUIRED) int phaseTotal, String error, SteamStatsView stats) {
	}

	/**
	 * @param toAdd juegos del catálogo sin estado
	 * @param notFound juegos que no están en el catálogo
	 * @param inCollection los que están en la colección sin datos de copia física: entraron desde Steam
	 * @param statuses en qué estado quedarían los que no tienen, con cuántos en cada uno (ADR-353)
	 * @param history minutos por día de los últimos 30, desde que se vinculó
	 */
	record SteamStatsView(@Schema(requiredMode = REQUIRED) long games, @Schema(requiredMode = REQUIRED) long minutes,
			@Schema(requiredMode = REQUIRED) long minutes2Weeks, @Schema(requiredMode = REQUIRED) long unplayed,
			@Schema(requiredMode = REQUIRED) long achievementsUnlocked,
			@Schema(requiredMode = REQUIRED) long achievementsTotal, @Schema(requiredMode = REQUIRED) long perfectGames,
			@Schema(requiredMode = REQUIRED) long toAdd, @Schema(requiredMode = REQUIRED) long notFound,
			@Schema(requiredMode = REQUIRED) long inCollection,
			@Schema(requiredMode = REQUIRED) List<SteamStatusCountView> statuses,
			@Schema(requiredMode = REQUIRED) List<SteamDayView> history) {
	}

	record SteamStatusCountView(@Schema(requiredMode = REQUIRED) String status,
			@Schema(requiredMode = REQUIRED) long games) {
	}

	record SteamDayView(@Schema(requiredMode = REQUIRED) LocalDate day, @Schema(requiredMode = REQUIRED) int minutes) {
	}

	/** @param itemId item del catálogo, o null si no está @param tracked ya tiene estado @param status el que
	 * tiene o, si no, el que se le pondría */
	record SteamGameView(@Schema(requiredMode = REQUIRED) String appId, @Schema(requiredMode = REQUIRED) String name,
			UUID itemId, String hobby, String coverUrl, @Schema(requiredMode = REQUIRED) boolean tracked, String status,
			@Schema(requiredMode = REQUIRED) int minutes, @Schema(requiredMode = REQUIRED) int minutes2Weeks,
			Instant lastPlayedAt, @Schema(requiredMode = REQUIRED) int unlocked,
			@Schema(requiredMode = REQUIRED) int achievements) {
	}

	/** @param unlockedAt null si no se ha conseguido o Steam no guarda cuándo */
	record SteamAchievementView(@Schema(requiredMode = REQUIRED) String id, @Schema(requiredMode = REQUIRED) String name,
			String description, @Schema(requiredMode = REQUIRED) boolean unlocked, Instant unlockedAt) {
	}

	/** @param error código del último fallo (p. ej. el límite de la colección) */
	record SteamAddResultView(@Schema(requiredMode = REQUIRED) int added, @Schema(requiredMode = REQUIRED) int failed,
			String error) {
	}

	record SteamLinkRequest(boolean app) {
	}

	record SteamLinkView(@Schema(requiredMode = REQUIRED) String url) {
	}

	record SteamConfirmRequest(@NotBlank String code) {
	}

	/** null, como estaba. */
	record SteamConfigRequest(Boolean autoAdd, Boolean autoStatus) {
	}

	/**
	 * @param appIds null = todos los que no tienen estado
	 * @param status el mismo para todos; null = según lo jugado
	 * @param statuses el elegido para alguno, por su número de Steam: manda sobre los demás
	 */
	record SteamAddRequest(List<String> appIds, String status, Map<String, String> statuses) {
	}

	/** @param accounts cuentas vinculadas en el servidor */
	record SteamSettingsView(@Schema(requiredMode = REQUIRED) boolean hasApiKey,
			@Schema(requiredMode = REQUIRED) long accounts) {
	}

	/** @param apiKey vacía = quitar la guardada */
	record SteamSettingsRequest(String apiKey) {
	}

}
