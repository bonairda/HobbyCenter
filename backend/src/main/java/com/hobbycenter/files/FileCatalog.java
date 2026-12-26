package com.hobbycenter.files;

import java.util.Optional;
import java.util.UUID;

/** Consulta de ficheros subidos para otros módulos (p.ej. Content valida imágenes). */
public interface FileCatalog {

	Optional<StoredFile> find(UUID id);

	/**
	 * Contenido de la miniatura de una imagen viva (o del original si no tiene), para
	 * procesarla en el servidor, p.ej. la huella de la portada de una carta (ADR-159).
	 */
	Optional<byte[]> previewBytes(UUID id);

	/** Ruta relativa de la API que sirve el fichero (redirección a URL firmada). */
	static String url(UUID fileId) {
		return fileId == null ? null : "/api/v1/files/" + fileId;
	}

	/**
	 * Ruta de la miniatura (como máximo 480 px de lado) para listados y tarjetas; si el
	 * fichero no tiene, se sirve el original.
	 */
	static String thumbUrl(UUID fileId) {
		return fileId == null ? null : "/api/v1/files/" + fileId + "?size=thumb";
	}

	record StoredFile(UUID id, UUID ownerId, FilePurpose purpose, boolean publicFile, String contentType,
			Integer width, Integer height) {
	}

	enum FilePurpose {

		AVATAR, BANNER, ITEM_IMAGE, POST_ATTACHMENT, LISTING_PHOTO,
		/** Captura adjunta a una solicitud de ayuda (ADR-122). */
		SUPPORT,
		/** Foto de una copia de la colección (ADR-248). */
		COPY_PHOTO,
		/** Foto del paquete que se envía en una venta o un intercambio (ADR-331). */
		PACKAGE_PHOTO

	}

}
