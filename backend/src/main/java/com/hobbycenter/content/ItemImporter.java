package com.hobbycenter.content;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Alta y actualización de items desde integraciones externas (ADR-043). Los items
 * importados se publican directamente con origen {@code INTEGRATION}.
 *
 * <p>Los atributos se validan contra el schema publicado del tipo: los valores que no
 * encajan (p.ej. una plataforma que no está entre las opciones) se descartan en vez de
 * rechazar el item, y se informan en {@link ImportResult#droppedAttributes()}.
 */
public interface ItemImporter {

	/**
	 * Crea el item o, si {@code existingId} apunta a un item vivo, sobrescribe los
	 * campos que trae la importación (título, descripción, fecha, portada, galería y
	 * los atributos informados); categorías, tags y el resto de atributos se conservan.
	 */
	ImportResult upsert(ImportedItem item);

	/** Relaciona dos items (p.ej. DLC {@code EXPANSION_OF} juego) si no lo estaban ya. */
	void relate(UUID sourceItemId, UUID targetItemId, String relationType);

	/**
	 * Guarda el puesto de popularidad de los items (el primero, el más popular), con el que se ordena
	 * el catálogo por relevancia (ADR-121). Los que no estén en la lista conservan el suyo.
	 */
	void rankByPopularity(List<UUID> itemIds);

	/** El item existe y no está borrado. */
	boolean exists(UUID itemId);

	/**
	 * @param existingId item a actualizar; null para crearlo
	 * @param actorId usuario que lanza la importación (null si es un job programado)
	 * @param screenshotFileIds galería; null = no tocarla
	 * @param titleI18n títulos localizados ({@code es}, {@code en}) que trae el proveedor;
	 * null o vacío = conservar los que tenga el item
	 */
	record ImportedItem(UUID existingId, UUID contentTypeId, String title, String description,
			Map<String, Object> attributes, LocalDate releaseDate, UUID coverFileId, List<UUID> screenshotFileIds,
			UUID actorId, Map<String, String> titleI18n, Map<String, String> descriptionI18n) {

		/** Sin descripciones localizadas (proveedores que solo dan una). */
		public ImportedItem(UUID existingId, UUID contentTypeId, String title, String description,
				Map<String, Object> attributes, LocalDate releaseDate, UUID coverFileId, List<UUID> screenshotFileIds,
				UUID actorId, Map<String, String> titleI18n) {
			this(existingId, contentTypeId, title, description, attributes, releaseDate, coverFileId, screenshotFileIds,
					actorId, titleI18n, null);
		}

	}

	record ImportResult(UUID itemId, boolean created, List<String> droppedAttributes) {
	}

}
