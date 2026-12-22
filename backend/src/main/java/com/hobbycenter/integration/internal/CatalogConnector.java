package com.hobbycenter.integration.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.hobbycenter.content.ItemImporter.ImportedEdition;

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

	/** Trae precios que cambian cada día: la ficha los pide de nuevo al abrirla (ADR-174). */
	default boolean livePrices() {
		return false;
	}

	/** Claves de credenciales que necesita (p.ej. clientId, clientSecret). */
	List<String> credentialKeys();

	/** Comprueba las credenciales; lanza {@link ConnectorException} si fallan. */
	void test(Map<String, String> credentials);

	List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String query, int limit);

	/**
	 * Una impresión concreta de una carta, por lo que pone su pie (ADR-127). Vacío si el proveedor no
	 * sabe buscar así o no la encuentra: entonces se busca por el nombre.
	 */
	default List<ExternalHit> searchPrint(Map<String, String> credentials, PrintRef print, int limit) {
		return List.of();
	}

	/**
	 * @param name nombre leído; @param setCode código de la colección; @param number número en ella
	 * @param total cartas de la colección; @param passcode código de 8 cifras de Yu-Gi-Oh!
	 */
	record PrintRef(String name, String setCode, String number, Integer total, String passcode) {

		/** Solo letras y cifras (y el guion de «OP01-077»): los valores van dentro de la consulta del proveedor. */
		public PrintRef {
			setCode = clean(setCode);
			number = number != null && number.matches("[A-Za-z]{1,4}[0-9]{0,3}-[0-9]{2,3}") ? number : clean(number);
			passcode = clean(passcode);
		}

		boolean isEmpty() {
			return number == null && passcode == null;
		}

		private static String clean(String s) {
			return s != null && s.matches("[A-Za-z0-9]{1,10}") ? s : null;
		}

	}

	/** Registros completos; los ids que no existen se omiten. */
	List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds);

	/**
	 * Ids de los items más populares (sin DLC), en orden. Con un {@code limit} mayor que su lista de
	 * populares sigue con el resto de su catálogo, si el proveedor deja recorrerlo (ADR-128).
	 */
	List<String> popular(Map<String, String> credentials, int limit);

	/**
	 * Subconjunto de {@code externalIds} modificados en el proveedor después de {@code since}. Una fuente
	 * cuyo catálogo se tiene entero puede añadir lo nuevo (ADR-230).
	 */
	List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since);

	/** Descarga una imagen devuelta por este conector (solo de su CDN). */
	byte[] download(String url);

	/**
	 * Resultado de búsqueda.
	 * @param set edición de una carta, y {@code number} su número (null si no es una carta o no se sabe)
	 */
	record ExternalHit(String externalId, String title, Integer year, String coverUrl, List<String> platforms,
			String set, String number) {

		ExternalHit(String externalId, String title, Integer year, String coverUrl, List<String> platforms) {
			this(externalId, title, year, coverUrl, platforms, null, null);
		}

	}

	/**
	 * @param typeCode tipo de contenido destino si no es el de la integración (p.ej. DLC)
	 * @param parentExternalId item padre (juego base de un DLC)
	 * @param attributes ya traducidos a valores del schema
	 * @param titleI18n títulos localizados ({@code es}, {@code en}); null si el proveedor no los da
	 * @param related otras obras de la misma fuente y cómo se relacionan (ADR-160): id externo → tipo de
	 * {@code item_relations} desde este item (SEQUEL_OF: este es secuela de aquel), o con «<» delante si
	 * va al revés (<SEQUEL_OF: aquel es secuela de este). Se enlazan cuando las dos están en el catálogo.
	 * @param codes códigos de barras de todas sus ediciones, para encontrarlo al escanear (ADR-233)
	 * @param editions ediciones que se pueden elegir al añadirlo a la colección (ADR-234)
	 */
	record ExternalRecord(String externalId, String url, Instant updatedAt, String typeCode, String parentExternalId,
			String title, String description, LocalDate releaseDate, Map<String, Object> attributes, String coverUrl,
			List<String> screenshotUrls, Map<String, String> titleI18n, Map<String, String> descriptionI18n,
			Map<String, String> related, List<String> codes, List<ImportedEdition> editions) {

		ExternalRecord(String externalId, String url, Instant updatedAt, String typeCode, String parentExternalId,
				String title, String description, LocalDate releaseDate, Map<String, Object> attributes, String coverUrl,
				List<String> screenshotUrls, Map<String, String> titleI18n, Map<String, String> descriptionI18n,
				Map<String, String> related) {
			this(externalId, url, updatedAt, typeCode, parentExternalId, title, description, releaseDate, attributes,
					coverUrl, screenshotUrls, titleI18n, descriptionI18n, related, List.of(), List.of());
		}

		ExternalRecord(String externalId, String url, Instant updatedAt, String typeCode, String parentExternalId,
				String title, String description, LocalDate releaseDate, Map<String, Object> attributes, String coverUrl,
				List<String> screenshotUrls, Map<String, String> titleI18n, Map<String, String> descriptionI18n) {
			this(externalId, url, updatedAt, typeCode, parentExternalId, title, description, releaseDate, attributes,
					coverUrl, screenshotUrls, titleI18n, descriptionI18n, null);
		}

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

		/** Código HTTP de la respuesta; 0 si no la hubo. */
		private final int status;

		ConnectorException(String message, boolean authentication) {
			this(message, authentication, 0);
		}

		ConnectorException(String message, boolean authentication, int status) {
			super(message);
			this.authentication = authentication;
			this.status = status;
		}

		ConnectorException(String message, Throwable cause) {
			super(message, cause);
			this.authentication = false;
			this.status = 0;
		}

		boolean isAuthentication() {
			return authentication;
		}

		int status() {
			return status;
		}

	}

}
