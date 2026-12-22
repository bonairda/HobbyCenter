package com.hobbycenter.support.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Datos de entrada y salida de Support (ADR-122). */
final class SupportDtos {

	private SupportDtos() {
	}

	enum SupportKind {

		/** Funcionalidad nueva o mejora: se publica y se vota cuando el equipo la revisa. */
		FEATURE, IMPROVEMENT,
		/** Error o petición de ayuda: conversación privada con el equipo. */
		BUG, HELP;

		boolean idea() {
			return this == FEATURE || this == IMPROVEMENT;
		}

	}

	enum SupportStatus {

		NEW("Nueva", "New"), REVIEWING("En revisión", "Under review"), PLANNED("Planificada", "Planned"),
		IN_PROGRESS("En marcha", "In progress"), WAITING("Esperando respuesta", "Waiting for a reply"),
		DONE("Resuelta", "Solved"), DECLINED("No se hará", "Won't do");

		/** Como en la web, para la bandeja de mensajes. */
		final Map<String, String> label;

		SupportStatus(String es, String en) {
			this.label = Map.of("es", es, "en", en);
		}

		boolean closed() {
			return this == DONE || this == DECLINED;
		}

	}

	/** Desde dónde se envía: lo rellena la web y la persona lo ve antes de mandarlo. */
	record SupportContext(@Size(max = 300) String page, @Size(max = 40) String screen, @Size(max = 20) String language,
			Boolean app, @Size(max = 400) String browser) {
	}

	record CreateSupportTicketRequest(@NotNull SupportKind kind, @NotBlank @Size(max = 120) String title,
			@NotBlank @Size(max = 4000) String body, @Valid SupportContext context,
			@Size(max = 3) List<UUID> imageIds) {
	}

	record SupportReplyRequest(@NotBlank @Size(max = 2000) String body) {
	}

	/** @param note respuesta que se ve junto a la solicitud (pública en las ideas); vacía la quita, null no la toca */
	record UpdateSupportTicketRequest(SupportKind kind, SupportStatus status, @Size(max = 1000) String note) {
	}

	record SupportTicketCreatedView(@Schema(requiredMode = REQUIRED) UUID id) {
	}

	record SupportTicketRow(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) SupportKind kind,
			@Schema(requiredMode = REQUIRED) String title, @Schema(requiredMode = REQUIRED) String excerpt,
			@Schema(requiredMode = REQUIRED) SupportStatus status, String note,
			@Schema(requiredMode = REQUIRED) long votes, @Schema(requiredMode = REQUIRED) boolean voted,
			@Schema(requiredMode = REQUIRED) boolean mine, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) Instant updatedAt) {
	}

	/** @param author solo para el equipo */
	record SupportMessageView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) boolean staff,
			@Schema(requiredMode = REQUIRED) boolean mine, String author, @Schema(requiredMode = REQUIRED) String body,
			@Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	/** Quien no es su autor (ni del equipo) solo ve la idea: sin mensajes ni capturas. */
	record SupportTicketView(@Schema(requiredMode = REQUIRED) SupportTicketRow ticket,
			@Schema(requiredMode = REQUIRED) String body, @Schema(requiredMode = REQUIRED) List<String> imageUrls,
			@Schema(requiredMode = REQUIRED) List<SupportMessageView> messages) {
	}

	record AdminSupportTicketRow(@Schema(requiredMode = REQUIRED) SupportTicketRow ticket, String author,
			@Schema(requiredMode = REQUIRED) boolean awaitingStaff) {
	}

	record AdminSupportTicketView(@Schema(requiredMode = REQUIRED) SupportTicketView detail, String author,
			@Schema(requiredMode = REQUIRED) boolean awaitingStaff, SupportContext context) {
	}

}
