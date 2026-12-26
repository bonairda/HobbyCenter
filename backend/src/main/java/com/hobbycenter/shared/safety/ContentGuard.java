package com.hobbycenter.shared.safety;

import java.util.UUID;

/**
 * Antispam y moderación preventiva (ADR-084). Lo llaman los módulos al publicar texto de una
 * persona; lo implementa Moderation. Las cuentas nuevas tienen límites por hora, los dominios
 * bloqueados se rechazan para todos y el contenido público dudoso (primeras aportaciones de
 * una cuenta nueva, enlaces sospechosos) entra en la cola de moderación sin dejar de verse.
 * Quien modera queda fuera de estas reglas.
 */
public interface ContentGuard {

	/** Tipo de contenido: los públicos (que se pueden reportar) dicen {@code true}. */
	enum Kind {

		POST(true), COMMENT(true), REVIEW(true), LISTING(true), REPLY(false), MESSAGE(false), EDITION(false), JOURNAL(false),
		/** Ideas, errores y ayuda: las ideas no se publican hasta que el equipo las revisa (ADR-122). */
		SUPPORT(false),
		/** Nombre y descripción de una lista o un set propio públicos (ADR-116). */
		LIST(true),
		/**
		 * Nombre y descripción de un producto propio de una tienda (ADR-140). No entra en la cola de
		 * reportes: las tiendas las verifica y suspende quien tiene {@code shop.moderate}.
		 */
		PRODUCT(false),
		/** Un sorteo de una tienda o de una persona (ADR-326). Se retira desde {@code /admin/raffles}. */
		RAFFLE(false);

		private final boolean reviewable;

		Kind(boolean reviewable) {
			this.reviewable = reviewable;
		}

		/** Público y con un tipo de reporte: puede entrar en la cola de moderación. */
		public boolean reviewable() {
			return reviewable;
		}

	}

	/**
	 * Antes de guardar. Lanza 429 {@code new-account-limit} si una cuenta nueva supera su límite
	 * por hora, 422 {@code content-blocked} con un dominio bloqueado y 422 {@code too-many-links}
	 * si una cuenta nueva pone demasiados enlaces.
	 */
	void check(UUID authorId, Kind kind, String text);

	/**
	 * Después de guardar contenido público: si toca revisión preventiva, crea un reporte
	 * automático para moderación (el contenido sigue visible).
	 */
	void published(UUID authorId, Kind kind, UUID contentId, String text);

}
