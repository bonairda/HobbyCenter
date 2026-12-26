package com.hobbycenter.shared.inbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Hilos de conversación de una persona para su bandeja única de mensajes (ADR-094): mensajes
 * directos (Messaging), compras del mercado (Marketplace) y reservas (Shops). Cada módulo da los
 * suyos con sus tablas; Messaging los junta y lleva hasta dónde ha leído cada hilo.
 */
public interface InboxSource {

	/** {@code DIRECT}, {@code MARKETPLACE} o {@code RESERVATION}. */
	String source();

	/** Hilos con algún mensaje, los más recientes primero (como mucho {@code limit}). */
	List<InboxThread> threads(UUID userId, int limit);

	/**
	 * Mensajes propios que llevan ese texto, del más nuevo al más antiguo (ADR-341): cada uno, como su hilo con
	 * el trozo del mensaje. Sin lo borrado ni lo de personas bloqueadas.
	 * @param like el texto listo para {@code LIKE} (ver {@link #like})
	 */
	default List<InboxThread> search(UUID userId, String text, String like, int limit) {
		return List.of();
	}

	/** Para {@code hc_unaccent(lower(body)) LIKE hc_unaccent(:q)}: en minúsculas y sin comodines suyos. */
	static String like(String text) {
		return "%" + text.toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
	}

	/** El trozo de un mensaje donde está el texto, en una línea. */
	static String around(String body, String text) {
		String line = body == null ? "" : body.replaceAll("\\s+", " ").strip();
		int at = Math.max(0, plain(line).indexOf(plain(text)));
		int from = at <= 40 ? 0 : line.offsetByCodePoints(at, -Math.min(30, line.codePointCount(0, at)));
		int to = Math.min(line.length(), from + 140);
		return (from > 0 ? "…" : "") + line.substring(from, to) + (to < line.length() ? "…" : "");
	}

	/** Sin acentos ni mayúsculas, con las mismas posiciones que el original. */
	private static String plain(String text) {
		StringBuilder out = new StringBuilder(text.length());
		for (char c : text.toCharArray()) {
			out.append(Character.toLowerCase(java.text.Normalizer.normalize(String.valueOf(c), java.text.Normalizer.Form.NFD).charAt(0)));
		}
		return out.toString();
	}

	/**
	 * @param id el hilo en su módulo (conversación, transacción o reserva)
	 * @param title con quién o sobre qué (el item, la tienda)
	 * @param otherUserId la otra persona (null si es una tienda)
	 * @param lastAuthorId quién escribió el último mensaje
	 * @param route pantalla del hilo
	 * @param icon icono de Material
	 */
	record InboxThread(String source, UUID id, String title, UUID otherUserId, String lastBody, UUID lastAuthorId,
			Instant lastAt, String route, String icon) {
	}

}
