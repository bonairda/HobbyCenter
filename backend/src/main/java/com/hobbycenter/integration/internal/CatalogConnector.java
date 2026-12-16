package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Conector con un catálogo externo. Traduce los datos del proveedor a valores del
 * schema del hobby usando el {@code mapping} de la integración; el motor de
 * importación ({@link ImportEngine}) es común a todos los conectores (ADR-043).
 */
interface CatalogConnector {

	/** Código de la integración que atiende (columna {@code integrations.code}). */
	String code();

	/** Sección del hobby a la que pertenece todo lo que trae (ADR-124), p. ej. su juego de cartas; null = ninguna. */
	default String section() {
		return null;
	}

	/** Claves de credenciales que necesita (p.ej. clientId, clientSecret). */
	List<String> credentialKeys();

	/** Comprueba las credenciales; lanza {@link ConnectorException} si fallan. */
	void test(Map<String, String> credentials);

	List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String query, int limit);

	/** Registros completos; los ids que no existen se omiten. */
	List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds);

	/** Ids de los items más populares (sin DLC), para la importación completa. */
	List<String> popular(Map<String, String> credentials, int limit);

	/** Subconjunto de {@code externalIds} modificados en el proveedor después de {@code since}. */
	List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since);

	/** Descarga una imagen devuelta por este conector (solo de su CDN). */
	byte[] download(String url);

	/** Resultado de búsqueda. */
	record ExternalHit(String externalId, String title, Integer year, String coverUrl, List<String> platforms) {
	}

	/**
	 * @param typeCode tipo de contenido destino si no es el de la integración (p.ej. DLC)
	 * @param parentExternalId item padre (juego base de un DLC)
	 * @param attributes ya traducidos a valores del schema
	 * @param titleI18n títulos localizados ({@code es}, {@code en}); null si el proveedor no los da
	 */
	record ExternalRecord(String externalId, String url, Instant updatedAt, String typeCode, String parentExternalId,
			String title, String description, LocalDate releaseDate, Map<String, Object> attributes, String coverUrl,
			List<String> screenshotUrls, Map<String, String> titleI18n, Map<String, String> descriptionI18n) {

		ExternalRecord(String externalId, String url, Instant updatedAt, String typeCode, String parentExternalId,
				String title, String description, LocalDate releaseDate, Map<String, Object> attributes, String coverUrl,
				List<String> screenshotUrls, Map<String, String> titleI18n) {
			this(externalId, url, updatedAt, typeCode, parentExternalId, title, description, releaseDate, attributes,
					coverUrl, screenshotUrls, titleI18n, null);
		}

		ExternalRecord(String externalId, String url, Instant updatedAt, String typeCode, String parentExternalId,
				String title, String description, LocalDate releaseDate, Map<String, Object> attributes, String coverUrl,
				List<String> screenshotUrls) {
			this(externalId, url, updatedAt, typeCode, parentExternalId, title, description, releaseDate, attributes,
					coverUrl, screenshotUrls, null, null);
		}

	}

	/** Fallo del proveedor (credenciales, red, límites). */
	class ConnectorException extends RuntimeException {

		private final boolean authentication;

		ConnectorException(String message, boolean authentication) {
			super(message);
			this.authentication = authentication;
		}

		ConnectorException(String message, Throwable cause) {
			super(message, cause);
			this.authentication = false;
		}

		boolean isAuthentication() {
			return authentication;
		}

	}

}
